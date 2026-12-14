package shrinejar.roomscanner_catalogueservice.city;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

/** CAT-1: cities a provider may pick for a branch. */
@RestController
@RequestMapping("/cities")
class CityController {

    private final CityExternalApi cityExternalApi;

    CityController(CityExternalApi cityExternalApi) {
        this.cityExternalApi = cityExternalApi;
    }

    @GetMapping
    List<CityView> listCities() {
        return cityExternalApi.listCities();
    }
}
