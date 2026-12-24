package shrinejar.roomscanner_catalogueservice.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.provider.dto.ProfileChangedMessage;
import shrinejar.roomscanner_catalogueservice.provider.dto.ProviderSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException;

/** B1: what a profile message must hold, and what is stored from it. */
@ExtendWith(MockitoExtension.class)
class ProviderProfileServiceTest {

    private static final String PROVIDER = "9daf4ec4-f022-5c60-857c-7075316d9512";

    @Mock
    private ProviderSummaryRepository providerSummaryRepository;

    @InjectMocks
    private ProviderProfileService service;

    private static ProfileChangedMessage message(String companyName, String providerType, String logoUrl, Long version) {
        return new ProfileChangedMessage(PROVIDER, companyName, providerType, logoUrl, version);
    }

    @Test
    void storesANewerProfileWithTidiedValues() {
        when(providerSummaryRepository.saveIfNewer(any())).thenReturn(true);

        boolean stored = service.apply(message("  Sheraton Saigon ", "HOTEL", " https://cdn.example/logo.png ", 4L));

        assertThat(stored).isTrue();
        verify(providerSummaryRepository).saveIfNewer(new ProviderSummary(UUID.fromString(PROVIDER), "Sheraton Saigon",
            ProviderType.HOTEL, "https://cdn.example/logo.png", 4L));
    }

    @Test
    void reportsAnUpdateThatWasNotNewer() {
        when(providerSummaryRepository.saveIfNewer(any())).thenReturn(false);

        assertThat(service.apply(message("Sheraton", "HOTEL", null, 1L))).isFalse();
    }

    @ParameterizedTest
    @CsvSource({ "MOTEL_HOSTEL, MOTEL_HOSTEL", "Motel/Hostel, MOTEL_HOSTEL", "homestay, HOMESTAY", "Resort, RESORT" })
    void takesTheCodeOrTheLabelForTheProviderType(String sent, ProviderType stored) {
        when(providerSummaryRepository.saveIfNewer(any())).thenReturn(true);

        service.apply(message("Ben Thanh Guesthouse", sent, null, 1L));

        verify(providerSummaryRepository).saveIfNewer(
            new ProviderSummary(UUID.fromString(PROVIDER), "Ben Thanh Guesthouse", stored, null, 1L));
    }

    @Test
    void keepsNoLogoWhenNoneIsSent() {
        when(providerSummaryRepository.saveIfNewer(any())).thenReturn(true);

        service.apply(message("Rex", "HOTEL", "   ", 2L));

        verify(providerSummaryRepository).saveIfNewer(new ProviderSummary(UUID.fromString(PROVIDER), "Rex", ProviderType.HOTEL, null, 2L));
    }

    @Test
    void refusesAMessageThatCanNeverBeStoredAndSaysEverythingWrongWithIt() {
        ProfileChangedMessage broken = new ProfileChangedMessage("not-a-uuid", " ", "CASTLE", "javascript:alert(1)", 0L);

        assertThatThrownBy(() -> service.apply(broken))
            .isInstanceOf(InvalidMessageException.class)
            .hasMessageContaining("providerId")
            .hasMessageContaining("companyName")
            .hasMessageContaining("providerType")
            .hasMessageContaining("logoUrl")
            .hasMessageContaining("version");
        verifyNoInteractions(providerSummaryRepository);
    }

    @Test
    void refusesANameTooLongForTheTableAndAMissingVersion() {
        assertThatThrownBy(() -> service.apply(message("x".repeat(256), "HOTEL", null, 1L)))
            .isInstanceOf(InvalidMessageException.class).hasMessageContaining("companyName");
        assertThatThrownBy(() -> service.apply(message("Rex", "HOTEL", null, null)))
            .isInstanceOf(InvalidMessageException.class).hasMessageContaining("version");
        assertThatThrownBy(() -> service.apply(null)).isInstanceOf(InvalidMessageException.class);
        verifyNoInteractions(providerSummaryRepository);
    }
}
