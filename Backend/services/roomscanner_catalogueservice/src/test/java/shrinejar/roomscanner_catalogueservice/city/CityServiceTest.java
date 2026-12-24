package shrinejar.roomscanner_catalogueservice.city;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

/** Today in a city, at a moment when it is already tomorrow in Sydney. */
@ExtendWith(MockitoExtension.class)
class CityServiceTest {

    private static final CityView SAIGON = new CityView("VN-HCM", "Ho Chi Minh City", "VN", "Asia/Ho_Chi_Minh");
    private static final CityView SYDNEY = new CityView("AU-SYD", "Sydney", "AU", "Australia/Sydney");

    @Mock
    private CityRepository cityRepository;

    @Test
    void todayFollowsTheCitysTimeZone() {
        lenient().when(cityRepository.findById("VN-HCM")).thenReturn(Optional.of(SAIGON));
        lenient().when(cityRepository.findById("AU-SYD")).thenReturn(Optional.of(SYDNEY));
        lenient().when(cityRepository.findAll()).thenReturn(List.of(SYDNEY, SAIGON));
        CityService service = new CityService(cityRepository, Clock.fixed(Instant.parse("2026-12-24T14:00:00Z"), ZoneOffset.UTC));

        assertThat(service.today("VN-HCM")).isEqualTo(LocalDate.of(2026, 12, 24));
        assertThat(service.today("AU-SYD")).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(service.today(null)).isEqualTo(LocalDate.of(2026, 12, 24));   // the earliest of them
    }
}
