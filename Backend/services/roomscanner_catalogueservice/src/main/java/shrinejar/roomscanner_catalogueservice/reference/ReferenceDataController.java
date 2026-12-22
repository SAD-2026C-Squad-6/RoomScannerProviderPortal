package shrinejar.roomscanner_catalogueservice.reference;

import java.util.List;
import java.util.stream.Stream;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.reference.dto.ReferenceData;
import shrinejar.roomscanner_catalogueservice.reference.dto.ReferenceData.AmenityOption;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;

/** Choices for the branch and room forms, including the cities a branch may use. The same for every provider. */
@RestController
@RequestMapping(ApiPaths.CATALOGUE + "/reference-data")
class ReferenceDataController {

    private static final List<AmenityOption> AMENITIES =
        Stream.of(Amenity.values()).map(amenity -> new AmenityOption(amenity, amenity.label())).toList();

    private final CityExternalApi cityExternalApi;

    ReferenceDataController(CityExternalApi cityExternalApi) {
        this.cityExternalApi = cityExternalApi;
    }

    @GetMapping
    ReferenceData referenceData() {
        return new ReferenceData(List.of(ProviderType.values()), List.of(RoomType.values()), AMENITIES, cityExternalApi.listCities());
    }
}
