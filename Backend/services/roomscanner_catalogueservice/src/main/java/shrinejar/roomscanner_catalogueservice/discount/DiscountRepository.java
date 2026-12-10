package shrinejar.roomscanner_catalogueservice.discount;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageView;
import shrinejar.roomscanner_catalogueservice.shared.dto.DiscountPackageSummary;

@Repository
class DiscountRepository {

    private static final String SELECT_VIEW = """
        SELECT package_id, name, type, value, currency, version, status, effective_until, created_at
        FROM discount_package
        """;

    private final JdbcClient catalogueDBClient;

    DiscountRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    void insert(UUID packageId, UUID providerId, String name, String type, BigDecimal value, String currency) {
        catalogueDBClient
            .sql("""
                INSERT INTO discount_package (package_id, provider_id, name, type, value, currency)
                VALUES (:packageId, :providerId, :name, :type, :value, :currency)
                """)
            .param("packageId", packageId)
            .param("providerId", providerId)
            .param("name", name)
            .param("type", type)
            .param("value", value)
            .param("currency", currency)
            .update();
    }

    // Returns false when the package was not active (already cancelled) or not the provider's
    boolean cancel(UUID packageId, UUID providerId) {
        int rows = catalogueDBClient
            .sql("""
                UPDATE discount_package
                SET status = 'CANCELLED', effective_until = now(), version = version + 1
                WHERE package_id = :packageId AND provider_id = :providerId AND status = 'ACTIVE'
                """)
            .param("packageId", packageId)
            .param("providerId", providerId)
            .update();
        return rows == 1;
    }

    Optional<DiscountPackageView> findByIdAndProvider(UUID packageId, UUID providerId) {
        return catalogueDBClient
            .sql(SELECT_VIEW + " WHERE package_id = :packageId AND provider_id = :providerId")
            .param("packageId", packageId)
            .param("providerId", providerId)
            .query(DiscountPackageView.class)
            .optional();
    }

    List<DiscountPackageView> findAllByProvider(UUID providerId) {
        return catalogueDBClient
            .sql(SELECT_VIEW + " WHERE provider_id = :providerId ORDER BY status, created_at DESC")
            .param("providerId", providerId)
            .query(DiscountPackageView.class)
            .list();
    }

    Optional<DiscountPackageSummary> findSummary(UUID packageId) {
        return catalogueDBClient
            .sql("""
                SELECT package_id, provider_id, name, type, value, currency, version, status
                FROM discount_package WHERE package_id = :packageId
                """)
            .param("packageId", packageId)
            .query(DiscountPackageSummary.class)
            .optional();
    }
}
