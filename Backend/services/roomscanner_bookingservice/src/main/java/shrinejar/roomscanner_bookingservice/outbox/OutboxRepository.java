package shrinejar.roomscanner_bookingservice.outbox;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class OutboxRepository {

    private final Map<Short, JdbcClient> shardClients;

    OutboxRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    Set<Short> getShardIds() {
        return shardClients.keySet();
    }

    void insert(short shardId, UUID eventId, String topic, String key, String payload) {
        shardClients.get(shardId)
            .sql("""
                INSERT INTO outbox_event (event_id, topic, event_key, payload)
                VALUES (:eventId, :topic, :key, CAST(:payload AS jsonb))
                """)
            .param("eventId", eventId)
            .param("topic", topic)
            .param("key", key)
            .param("payload", payload)
            .update();
    }

    // Takes the shard's relay lock until the transaction ends. Returns false when the other copy of Booking has it
    boolean tryLockRelay(short shardId) {
        return shardClients.get(shardId)
            .sql("SELECT pg_try_advisory_xact_lock(hashtext('booking.outbox-relay'))")
            .query(Boolean.class)
            .single();
    }

    // The oldest events of every topic, so a topic that cannot be reached never fills the whole list
    List<OutboxEvent> findUnpublished(short shardId, int limitPerTopic) {
        return shardClients.get(shardId)
            .sql("""
                SELECT event_id, topic, event_key AS key,
                       CAST(payload || jsonb_build_object('eventId', event_id) AS text) AS payload
                FROM (SELECT *, row_number() OVER (PARTITION BY topic ORDER BY sequence_no) AS place
                      FROM outbox_event WHERE published_at IS NULL) AS waiting
                WHERE place <= :limitPerTopic
                ORDER BY sequence_no
                """)
            .param("limitPerTopic", limitPerTopic)
            .query(OutboxEvent.class)
            .list();
    }

    void markPublished(short shardId, List<UUID> eventIds) {
        shardClients.get(shardId)
            .sql("UPDATE outbox_event SET published_at = clock_timestamp() WHERE event_id IN (:eventIds)")
            .param("eventIds", eventIds)
            .update();
    }
}
