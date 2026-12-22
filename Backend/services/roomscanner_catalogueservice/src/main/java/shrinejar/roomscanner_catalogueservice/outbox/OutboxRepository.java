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

    void insert(UUID eventId, String topic, String key, String payloadJson) {
        catalogueDBClient
            .sql("""
                INSERT INTO outbox_event (event_id, topic, event_key, payload)
                VALUES (:eventId, :topic, :key, CAST(:payload AS jsonb))
                """)
            .param("eventId", eventId)
            .param("topic", topic)
            .param("key", key)
            .param("payload", payloadJson)
            .update();
    }

    /** Takes the relay lock until the transaction ends, or answers false if another instance holds it. */
    boolean tryLockRelay() {
        return catalogueDBClient
            .sql("SELECT pg_try_advisory_xact_lock(hashtext('catalogue.outbox-relay'))")
            .query(Boolean.class)
            .single();
    }

    List<OutboxEvent> findUnpublished(int limit) {
        return catalogueDBClient
            .sql("""
                SELECT event_id, topic, event_key AS key,
                       CAST(payload || jsonb_build_object('eventId', event_id) AS text) AS payload
                FROM outbox_event
                WHERE published_at IS NULL
                ORDER BY sequence_no
                LIMIT :limit
                """)
            .param("limit", limit)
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
