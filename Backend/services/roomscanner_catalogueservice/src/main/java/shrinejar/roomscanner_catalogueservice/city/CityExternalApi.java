package shrinejar.roomscanner_catalogueservice.city;

import java.util.List;
import java.util.Optional;

import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

/** Cities of the squad's subregion. Used by the city controller and by other modules (branch, search). */
public interface CityExternalApi {

    List<CityView> listCities();

    Optional<CityView> findCity(String cityId);
}
