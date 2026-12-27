package shrinejar.roomscanner_catalogueservice.city;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

@Service
class CityService implements CityExternalApi {

    private final CityRepository cityRepository;
    private final Clock clock;

    CityService(CityRepository cityRepository, Clock clock) {
        this.cityRepository = cityRepository;
        this.clock = clock;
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

    @Override
    public LocalDate today(String cityId) {
        return findCity(cityId).map(List::of).orElseGet(this::listCities).stream()
            .map(city -> LocalDate.now(clock.withZone(ZoneId.of(city.timeZone()))))
            .min(Comparator.naturalOrder())
            .orElseThrow();
    }
}
