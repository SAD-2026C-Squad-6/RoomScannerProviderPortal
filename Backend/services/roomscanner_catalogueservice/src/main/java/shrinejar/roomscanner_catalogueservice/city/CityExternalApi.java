package shrinejar.roomscanner_catalogueservice.city;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

/** Cities of the squad's subregion. Used by other modules (reference data, branch, search). */
public interface CityExternalApi {

    List<CityView> listCities();

    Optional<CityView> findCity(String cityId);

    /** Today's date in the city. Without a known city, the earliest date in any of them, so nobody's today is in the past. */
    LocalDate today(String cityId);
}
