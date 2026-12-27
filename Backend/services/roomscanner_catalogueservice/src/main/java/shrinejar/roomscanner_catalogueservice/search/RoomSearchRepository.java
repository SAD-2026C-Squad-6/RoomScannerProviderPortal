package shrinejar.roomscanner_catalogueservice.search;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;

@Repository
class RoomSearchRepository {

    private final JdbcClient catalogueDBClient;

    RoomSearchRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    /**
     * Narrows, then scores (guide, "Narrowing and scoring"): 1 point per name word in the provider's name, 1 for
     * an asked room type and 1 per asked amenity. Name words hold only letters and digits, so they are safe in LIKE.
     */
    List<RoomMatch> findMatches(String cityId, UUID providerId, SearchCriteria criteria) {
        return catalogueDBClient
            .sql("""
                WITH scored AS MATERIALIZED (   -- so each score is worked out once, not for every use below
                    SELECT rl.room_id, ps.provider_id, ps.company_name, ps.search_name, ps.provider_type, ps.logo_url,
                           (SELECT count(*) FROM unnest(CAST(:nameWords AS text[])) AS word
                            WHERE ps.search_name LIKE '%' || word || '%')
                           + CASE WHEN rl.room_type = ANY (CAST(:roomTypes AS text[])) THEN 1 ELSE 0 END
                           + (SELECT count(*) FROM room_amenity ra
                              WHERE ra.room_id = rl.room_id AND ra.amenity_code = ANY (CAST(:amenities AS text[]))) AS score
                    FROM room_listing rl
                    JOIN room_identity ri ON ri.room_id = rl.room_id
                    JOIN branch b ON b.branch_id = ri.branch_id
                    JOIN provider_summary ps ON ps.provider_id = ri.provider_id
                    WHERE rl.status = 'ACTIVE'
                      AND (CAST(:cityId AS text) IS NULL OR b.city_id = :cityId)
                      AND (CAST(:providerId AS uuid) IS NULL OR ri.provider_id = :providerId)
                      AND (cardinality(CAST(:providerTypes AS text[])) = 0
                           OR ps.provider_type = ANY (CAST(:providerTypes AS text[])))
                )
                SELECT room_id, score, provider_id, company_name, search_name, provider_type, logo_url,
                       max(score) OVER (PARTITION BY provider_id) AS provider_score
                FROM scored
                WHERE score > 0 OR NOT :scoresRooms
                ORDER BY provider_score DESC, search_name, provider_id, score DESC, room_id
                """)
            .param("cityId", cityId)
            .param("providerId", providerId)
            .param("providerTypes", names(criteria.providerTypes()))
            .param("roomTypes", names(criteria.roomTypes()))
            .param("amenities", names(criteria.amenities()))
            .param("nameWords", names(criteria.nameWords()))
            .param("scoresRooms", criteria.scoresRooms())
            .query(RoomMatch.class)
            .list();
    }

    // An array is sent as one parameter, so an empty filter needs no SQL of its own
    private static String[] names(Collection<?> values) {
        return values.stream().map(Object::toString).toArray(String[]::new);
    }
}
