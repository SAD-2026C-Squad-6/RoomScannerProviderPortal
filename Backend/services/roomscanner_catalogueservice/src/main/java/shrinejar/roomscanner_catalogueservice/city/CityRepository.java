package shrinejar.roomscanner_catalogueservice.city;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

@Repository
class CityRepository {

    private static final String SELECT_CITY = """
        SELECT city_id, name, country_code, time_zone
        FROM city
        """;

    private final JdbcClient catalogueDBClient;

    CityRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    List<CityView> findAll() {
        return catalogueDBClient
            .sql(SELECT_CITY + " ORDER BY country_code, name")
            .query(CityView.class)
            .list();
    }

    Optional<CityView> findById(String cityId) {
        return catalogueDBClient
            .sql(SELECT_CITY + " WHERE city_id = :cityId")
            .param("cityId", cityId)
            .query(CityView.class)
            .optional();
    }
}
