package shrinejar.roomscanner_catalogueservice.outbox;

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
}
