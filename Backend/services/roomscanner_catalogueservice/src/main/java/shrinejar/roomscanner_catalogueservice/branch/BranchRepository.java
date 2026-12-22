package shrinejar.roomscanner_catalogueservice.branch;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.branch.model.BranchModel;
import shrinejar.roomscanner_catalogueservice.shared.dto.BranchLocation;
import shrinejar.roomscanner_catalogueservice.shared.paging.PageRequest;

@Repository
class BranchRepository {

    // activeRoomCount is filled in by the service from the room module
    private static final String SELECT_VIEW = """
        SELECT b.branch_id, b.name, b.address, b.city_id, c.name AS city_name, c.country_code, c.time_zone,
               p.provider_type AS provider_category, b.version, b.created_at, b.updated_at, 0 AS active_room_count
        FROM branch b
        JOIN city c ON c.city_id = b.city_id
        LEFT JOIN provider_summary p ON p.provider_id = b.provider_id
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

    // Raises the version; the caller has already locked the row and checked the version it was sent
    void update(BranchModel branch) {
        catalogueDBClient
            .sql("""
                UPDATE branch
                SET city_id = :cityId, name = :name, address = :address, version = version + 1, updated_at = now()
                WHERE branch_id = :branchId AND provider_id = :providerId
                """)
            .param("branchId", branch.branchId())
            .param("providerId", branch.providerId())
            .param("cityId", branch.cityId())
            .param("name", branch.name())
            .param("address", branch.address())
            .update();
    }

    // Locks the provider's branch row until the transaction ends (R14)
    Optional<BranchModel> lockOwned(UUID branchId, UUID providerId) {
        return catalogueDBClient
            .sql("""
                SELECT branch_id, provider_id, city_id, name, address, version
                FROM branch WHERE branch_id = :branchId AND provider_id = :providerId
                FOR UPDATE
                """)
            .param("branchId", branchId)
            .param("providerId", providerId)
            .query(BranchModel.class)
            .optional();
    }

    Optional<BranchLocation> lockOwnedLocation(UUID branchId, UUID providerId) {
        return catalogueDBClient
            .sql("""
                SELECT b.branch_id, b.city_id, c.time_zone
                FROM branch b JOIN city c ON c.city_id = b.city_id
                WHERE b.branch_id = :branchId AND b.provider_id = :providerId
                FOR UPDATE OF b
                """)
            .param("branchId", branchId)
            .param("providerId", providerId)
            .query(BranchLocation.class)
            .optional();
    }

    // Oldest first
    List<BranchView> findPageByProvider(UUID providerId, PageRequest page) {
        return catalogueDBClient
            .sql(SELECT_VIEW + """
                WHERE b.provider_id = :providerId
                  AND (CAST(:afterId AS uuid) IS NULL
                       OR (b.created_at, b.branch_id) > (CAST(:afterTime AS timestamptz), CAST(:afterId AS uuid)))
                ORDER BY b.created_at, b.branch_id
                LIMIT :rows
                """)
            .param("providerId", providerId)
            .param("afterTime", page.afterTime())
            .param("afterId", page.afterId())
            .param("rows", page.rowsToRead())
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
