package shrinejar.roomscanner_bookingservice.inventory;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.inventory.model.DiscountPackageModel;

@Repository
class DiscountRepository {

    private final Map<Short, JdbcClient> shardClients;

    DiscountRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    Optional<DiscountPackageModel> findRunning(short shardId, UUID providerId, UUID packageId) {
        return shardClients.get(shardId)
            .sql("""
                SELECT * FROM discount_package
                WHERE package_id = :packageId AND provider_id = :providerId AND cancelled_at IS NULL
                """)
            .param("packageId", packageId)
            .param("providerId", providerId)
            .query(DiscountPackageModel.class)
            .optional();
    }

    // The newest first
    List<DiscountPackageModel> findAll(short shardId, UUID providerId) {
        return shardClients.get(shardId)
            .sql("SELECT * FROM discount_package WHERE provider_id = :providerId ORDER BY created_at DESC, package_id")
            .param("providerId", providerId)
            .query(DiscountPackageModel.class)
            .list();
    }

    Optional<DiscountPackageModel> findForUpdate(short shardId, UUID providerId, UUID packageId) {
        return shardClients.get(shardId)
            .sql("SELECT * FROM discount_package WHERE package_id = :packageId AND provider_id = :providerId FOR UPDATE")
            .param("packageId", packageId)
            .param("providerId", providerId)
            .query(DiscountPackageModel.class)
            .optional();
    }

    // Throws DuplicateKeyException when a running package of the provider has the name
    DiscountPackageModel insert(short shardId, UUID packageId, UUID providerId, String name, int percentOff) {
        return shardClients.get(shardId)
            .sql("""
                INSERT INTO discount_package (package_id, provider_id, name, percent_off)
                VALUES (:packageId, :providerId, :name, :percentOff)
                RETURNING *
                """)
            .param("packageId", packageId)
            .param("providerId", providerId)
            .param("name", name)
            .param("percentOff", percentOff)
            .query(DiscountPackageModel.class)
            .single();
    }

    // Throws DuplicateKeyException like insert
    DiscountPackageModel update(short shardId, UUID packageId, String name, int percentOff) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE discount_package SET name = :name, percent_off = :percentOff, version = version + 1
                WHERE package_id = :packageId
                RETURNING *
                """)
            .param("name", name)
            .param("percentOff", percentOff)
            .param("packageId", packageId)
            .query(DiscountPackageModel.class)
            .single();
    }

    DiscountPackageModel cancel(short shardId, UUID packageId) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE discount_package SET cancelled_at = now(), version = version + 1
                WHERE package_id = :packageId
                RETURNING *
                """)
            .param("packageId", packageId)
            .query(DiscountPackageModel.class)
            .single();
    }
}
