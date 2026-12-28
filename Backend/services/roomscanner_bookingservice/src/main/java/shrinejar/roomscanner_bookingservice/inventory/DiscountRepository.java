package shrinejar.roomscanner_bookingservice.inventory;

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
}
