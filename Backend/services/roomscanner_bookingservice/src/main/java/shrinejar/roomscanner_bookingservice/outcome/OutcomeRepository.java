package shrinejar.roomscanner_bookingservice.outcome;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.outcome.model.OutcomeMessage;

/**
 * The messages CP has to confirm. The answer can arrive while the message is being sent again, so no update brings back
 * a message that has stopped.
 */
@Repository
class OutcomeRepository {

    private final Map<Short, JdbcClient> shardClients;

    OutcomeRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    Set<Short> getShardIds() {
        return shardClients.keySet();
    }

    void insert(short shardId, String outcomeId, String topic, String cpOrderId, String message, Instant firstSendAt) {
        shardClients.get(shardId)
            .sql("""
                INSERT INTO outcome_message (outcome_id, topic, cp_order_id, message, next_send_at)
                VALUES (:outcomeId, :topic, :cpOrderId, :message, :firstSendAt)
                """)
            .param("outcomeId", outcomeId)
            .param("topic", topic)
            .param("cpOrderId", cpOrderId)
            .param("message", message)
            .param("firstSendAt", utc(firstSendAt))
            .update();
    }

    // Takes the shard's lock until the transaction ends. Returns false when the other copy of Booking has it
    boolean tryLockSending(short shardId) {
        return shardClients.get(shardId)
            .sql("SELECT pg_try_advisory_xact_lock(hashtext('booking.outcome-sender'))")
            .query(Boolean.class)
            .single();
    }

    List<OutcomeMessage> findDue(short shardId, Instant now, int limit) {
        return shardClients.get(shardId)
            .sql("""
                SELECT outcome_id, topic, cp_order_id, message, times_sent FROM outcome_message
                WHERE next_send_at <= :now
                ORDER BY next_send_at
                LIMIT :limit
                """)
            .param("now", utc(now))
            .param("limit", limit)
            .query(OutcomeMessage.class)
            .list();
    }

    void markSent(short shardId, String outcomeId, Instant nextSendAt) {
        shardClients.get(shardId)
            .sql("""
                UPDATE outcome_message SET times_sent = times_sent + 1, next_send_at = :nextSendAt
                WHERE outcome_id = :outcomeId AND next_send_at IS NOT NULL
                """)
            .param("nextSendAt", utc(nextSendAt))
            .param("outcomeId", outcomeId)
            .update();
    }

    /** Stops sending it without CP's confirmation. Returns false when it had already stopped. */
    boolean stop(short shardId, String outcomeId, String failure) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE outcome_message SET next_send_at = NULL, failure = :failure
                WHERE outcome_id = :outcomeId AND next_send_at IS NOT NULL
                """)
            .param("failure", failure)
            .param("outcomeId", outcomeId)
            .update() == 1;
    }

    /** Also when the confirmation comes after we stopped sending. Returns false when it was already confirmed, or is unknown. */
    boolean confirm(short shardId, String outcomeId, Instant confirmedAt) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE outcome_message SET confirmed_at = :confirmedAt, next_send_at = NULL, failure = NULL
                WHERE outcome_id = :outcomeId AND confirmed_at IS NULL
                """)
            .param("confirmedAt", utc(confirmedAt))
            .param("outcomeId", outcomeId)
            .update() == 1;
    }

    // The driver takes no Instant
    private static OffsetDateTime utc(Instant time) {
        return time.atOffset(ZoneOffset.UTC);
    }
}
