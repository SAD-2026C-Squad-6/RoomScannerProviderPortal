package shrinejar.roomscanner_catalogueservice.eventpicks;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.eventpicks.dto.FavouritedEvent;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Repository
class EventInboxRepository {

    private final JdbcClient catalogueDBClient;
    private final JsonMapper jsonMapper;

    EventInboxRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient, JsonMapper jsonMapper) {
        this.catalogueDBClient = catalogueDBClient;
        this.jsonMapper = jsonMapper;
    }

    /** False when a message with this id is stored already. */
    boolean insert(String messageId, String correlationId, JsonNode data) {
        return catalogueDBClient
            .sql("""
                INSERT INTO event_inbox (message_id, correlation_id, data) VALUES (:messageId, :correlationId, CAST(:data AS jsonb))
                ON CONFLICT (message_id) DO NOTHING
                """)
            .param("messageId", messageId)
            .param("correlationId", correlationId)
            .param("data", json(data))
            .update() == 1;
    }

    // jsonb compares the content, so another order of the fields is still the same message
    boolean hasSameData(String messageId, JsonNode data) {
        return catalogueDBClient
            .sql("SELECT data = CAST(:data AS jsonb) FROM event_inbox WHERE message_id = :messageId")
            .param("messageId", messageId)
            .param("data", json(data))
            .query(Boolean.class)
            .single();
    }

    /** Empty while the event is still being worked on. */
    Optional<String> findAnswer(String messageId) {
        return catalogueDBClient
            .sql("SELECT CAST(answer AS text) FROM event_inbox WHERE message_id = :messageId AND status = 'DONE'")
            .param("messageId", messageId)
            .query(String.class)
            .optional();
    }

    /**
     * Counts one more attempt for the event that waited longest and puts off its next one: by "wait" for the first
     * tries, by "exhaustedWait" from the last retry on. If this instance stops halfway, the event simply comes up
     * again then, and no other instance takes it before that.
     */
    Optional<FavouritedEvent> claimDue(int retries, Duration wait, Duration exhaustedWait) {
        return catalogueDBClient
            .sql("""
                UPDATE event_inbox
                SET attempts = attempts + 1,
                    next_attempt_at = now() + interval '1 second' * CASE WHEN attempts < :retries THEN :wait ELSE :exhaustedWait END
                WHERE message_id = (
                    SELECT message_id FROM event_inbox
                    WHERE status = 'PROCESSING' AND next_attempt_at <= now()
                    ORDER BY next_attempt_at, message_id
                    LIMIT 1
                    FOR UPDATE SKIP LOCKED)
                RETURNING message_id, correlation_id, CAST(data AS text) AS data, attempts, received_at
                """)
            .param("retries", retries)
            .param("wait", wait.toSeconds())
            .param("exhaustedWait", exhaustedWait.toSeconds())
            .query((rs, rowNum) -> new FavouritedEvent(rs.getString("message_id"), rs.getString("correlation_id"),
                jsonMapper.readTree(rs.getString("data")), rs.getInt("attempts"), rs.getObject("received_at", OffsetDateTime.class)))
            .optional();
    }

    /** False when the event has an answer already. */
    boolean close(String messageId, String answer) {
        return catalogueDBClient
            .sql("""
                UPDATE event_inbox SET status = 'DONE', answer = CAST(:answer AS jsonb)
                WHERE message_id = :messageId AND status = 'PROCESSING'
                """)
            .param("messageId", messageId)
            .param("answer", answer)
            .update() == 1;
    }

    /** True once per event: after the first try and this many retries. */
    boolean markExhausted(String messageId, int retries) {
        return catalogueDBClient
            .sql("""
                UPDATE event_inbox SET exhausted_at = now()
                WHERE message_id = :messageId AND status = 'PROCESSING' AND attempts > :retries AND exhausted_at IS NULL
                """)
            .param("messageId", messageId)
            .param("retries", retries)
            .update() == 1;
    }

    int deleteAnsweredBefore(OffsetDateTime time) {
        return catalogueDBClient
            .sql("DELETE FROM event_inbox WHERE status = 'DONE' AND received_at < :time")
            .param("time", time)
            .update();
    }

    // A message without data is stored as JSON null, so it is refused like any other wrong one
    private static String json(JsonNode data) {
        return data.isMissingNode() ? "null" : data.toString();
    }
}
