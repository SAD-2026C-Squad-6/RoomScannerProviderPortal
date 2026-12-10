package shrinejar.roomscanner_catalogueservice.branch;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.branch.model.BranchModel;

@Repository
class BranchRepository {

    private static final String SELECT_VIEW = """
        SELECT b.branch_id, b.name, b.address, b.city_id, c.name AS city_name, c.country_code
        FROM branch b
        JOIN city c ON c.city_id = b.city_id
        """;

    private final JdbcClient catalogueDBClient;

    BranchRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    void insert(BranchModel branch) {
        catalogueDBClient
            .sql("""
                INSERT INTO branch (branch_id, provider_id, city_id, name, address)
                VALUES (:branchId, :providerId, :cityId, :name, :address)
                """)
            .param("branchId", branch.branchId())
            .param("providerId", branch.providerId())
            .param("cityId", branch.cityId())
            .param("name", branch.name())
            .param("address", branch.address())
            .update();
    }

    // Returns false when no branch with this id belongs to the provider
    boolean update(BranchModel branch) {
        int rows = catalogueDBClient
            .sql("""
                UPDATE branch
                SET city_id = :cityId, name = :name, address = :address, updated_at = now()
                WHERE branch_id = :branchId AND provider_id = :providerId
                """)
            .param("branchId", branch.branchId())
            .param("providerId", branch.providerId())
            .param("cityId", branch.cityId())
            .param("name", branch.name())
            .param("address", branch.address())
            .update();
        return rows == 1;
    }

    boolean existsByIdAndProvider(UUID branchId, UUID providerId) {
        return catalogueDBClient
            .sql("SELECT EXISTS (SELECT 1 FROM branch WHERE branch_id = :branchId AND provider_id = :providerId)")
            .param("branchId", branchId)
            .param("providerId", providerId)
            .query(Boolean.class)
            .single();
    }

    List<BranchView> findAllByProvider(UUID providerId) {
        return catalogueDBClient
            .sql(SELECT_VIEW + " WHERE b.provider_id = :providerId ORDER BY b.created_at")
            .param("providerId", providerId)
            .query(BranchView.class)
            .list();
    }

    Optional<BranchView> findByIdAndProvider(UUID branchId, UUID providerId) {
        return catalogueDBClient
            .sql(SELECT_VIEW + " WHERE b.branch_id = :branchId AND b.provider_id = :providerId")
            .param("branchId", branchId)
            .param("providerId", providerId)
            .query(BranchView.class)
            .optional();
    }
}
