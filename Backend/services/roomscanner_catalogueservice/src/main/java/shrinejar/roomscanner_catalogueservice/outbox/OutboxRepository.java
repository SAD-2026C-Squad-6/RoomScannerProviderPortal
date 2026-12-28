package shrinejar.roomscanner_catalogueservice.outbox;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class OutboxRepository {

    private final JdbcClient catalogueDBClient;

    OutboxRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    /** @param addsEventId whether the relay adds the eventId to the message */
    void insert(UUID eventId, String topic, String key, String payloadJson, boolean addsEventId) {
        catalogueDBClient
            .sql("""
                INSERT INTO outbox_event (event_id, topic, event_key, payload, adds_event_id)
                VALUES (:eventId, :topic, :key, CAST(:payload AS jsonb), :addsEventId)
                """)
            .param("eventId", eventId)
            .param("topic", topic)
            .param("key", key)
            .param("payload", payloadJson)
            .param("addsEventId", addsEventId)
            .update();
    }

    /** Takes the relay lock until the transaction ends, or answers false if another instance holds it. */
    boolean tryLockRelay() {
        return catalogueDBClient
            .sql("SELECT pg_try_advisory_xact_lock(hashtext('catalogue.outbox-relay'))")
            .query(Boolean.class)
            .single();
    }

    /** The oldest events of every topic, so a topic that cannot be reached never fills the whole answer. */
    List<OutboxEvent> findUnpublished(int limitPerTopic) {
        return catalogueDBClient
            .sql("""
                SELECT event_id, topic, event_key AS key,
                       CAST(CASE WHEN adds_event_id THEN payload || jsonb_build_object('eventId', event_id) ELSE payload END
                            AS text) AS payload
                FROM (SELECT *, row_number() OVER (PARTITION BY topic ORDER BY sequence_no) AS place
                      FROM outbox_event WHERE published_at IS NULL) AS waiting
                WHERE place <= :limitPerTopic
                ORDER BY sequence_no
                """)
            .param("limitPerTopic", limitPerTopic)
            .query(OutboxEvent.class)
            .list();
    }

    void markPublished(List<UUID> eventIds) {
        catalogueDBClient
            .sql("UPDATE outbox_event SET published_at = clock_timestamp() WHERE event_id IN (:eventIds)")
            .param("eventIds", eventIds)
            .update();
    }
}
