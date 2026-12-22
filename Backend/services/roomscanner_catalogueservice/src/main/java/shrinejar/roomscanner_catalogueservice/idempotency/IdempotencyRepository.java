package shrinejar.roomscanner_catalogueservice.idempotency;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IdempotencyRepository {

    private final JdbcClient catalogueDBClient;

    IdempotencyRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    /**
     * Takes the key for this transaction; false when it is already in use. A parallel request with the same key
     * waits here until the first one commits or rolls back. An expired key can be taken again.
     */
    boolean claim(UUID providerId, String key, String requestHash, OffsetDateTime now, OffsetDateTime expiresAt) {
        return catalogueDBClient
            .sql("""
                INSERT INTO idempotency_key AS k (provider_id, idempotency_key, request_hash, expires_at)
                VALUES (:providerId, :key, :requestHash, :expiresAt)
                ON CONFLICT (provider_id, idempotency_key) DO UPDATE
                SET request_hash = excluded.request_hash, response = NULL, expires_at = excluded.expires_at
                WHERE k.expires_at <= :now
                """)
            .param("providerId", providerId)
            .param("key", key)
            .param("requestHash", requestHash)
            .param("expiresAt", expiresAt)
            .param("now", now)
            .update() == 1;
    }

    StoredRequest find(UUID providerId, String key) {
        return catalogueDBClient
            .sql("SELECT request_hash, response FROM idempotency_key WHERE provider_id = :providerId AND idempotency_key = :key")
            .param("providerId", providerId)
            .param("key", key)
            .query(StoredRequest.class)
            .single();
    }

    void saveResponse(UUID providerId, String key, String responseJson) {
        catalogueDBClient
            .sql("""
                UPDATE idempotency_key SET response = CAST(:response AS jsonb)
                WHERE provider_id = :providerId AND idempotency_key = :key
                """)
            .param("providerId", providerId)
            .param("key", key)
            .param("response", responseJson)
            .update();
    }

    void release(UUID providerId, String key) {
        catalogueDBClient
            .sql("DELETE FROM idempotency_key WHERE provider_id = :providerId AND idempotency_key = :key")
            .param("providerId", providerId)
            .param("key", key)
            .update();
    }

    int deleteExpired(OffsetDateTime now) {
        return catalogueDBClient
            .sql("DELETE FROM idempotency_key WHERE expires_at <= :now")
            .param("now", now)
            .update();
    }
}
