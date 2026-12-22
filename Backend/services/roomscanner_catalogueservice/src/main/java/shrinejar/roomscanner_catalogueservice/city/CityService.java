package shrinejar.roomscanner_catalogueservice.city;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

@Service
class CityService implements CityExternalApi {

    private final CityRepository cityRepository;

    CityService(CityRepository cityRepository) {
        this.cityRepository = cityRepository;
    }

    @Override
    public List<CityView> listCities() {
        return cityRepository.findAll();
    }

    @Override
    public Optional<CityView> findCity(String cityId) {
        if (cityId == null || cityId.isBlank()) {
            return Optional.empty();
        }
        return cityRepository.findById(cityId);
    }
}
