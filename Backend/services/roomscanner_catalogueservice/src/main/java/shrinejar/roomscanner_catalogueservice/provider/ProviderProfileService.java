package shrinejar.roomscanner_catalogueservice.provider;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.provider.dto.ProfileChangedMessage;
import shrinejar.roomscanner_catalogueservice.provider.dto.ProviderSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException;

/**
 * B1 Provider profile sync: the Provider Summary is a copy of the public profile, newest version wins. A provider
 * shows up in search only once its first profile has arrived (PP-SEARCH-S01, S02).
 */
@Service
class ProviderProfileService implements ProviderProfileApi {

    static final int COMPANY_NAME_MAX = 255;   // provider_summary.company_name
    static final int LOGO_URL_MAX = 2048;

    private static final Logger log = LoggerFactory.getLogger(ProviderProfileService.class);

    private final ProviderSummaryRepository providerSummaryRepository;

    ProviderProfileService(ProviderSummaryRepository providerSummaryRepository) {
        this.providerSummaryRepository = providerSummaryRepository;
    }

    @Override
    public boolean apply(ProfileChangedMessage message) {
        ProviderSummary summary = read(message);
        if (providerSummaryRepository.saveIfNewer(summary)) {
            log.info("Provider {} profile stored at version {}", summary.providerId(), summary.version());
            return true;
        }
        log.info("Ignored provider.profile-changed for provider {} at version {}: not newer than the stored one",
            summary.providerId(), summary.version());
        return false;
    }

    /** Checks every field at once, so the dead-letter entry says everything that is wrong with the message. */
    private static ProviderSummary read(ProfileChangedMessage message) {
        if (message == null) {
            throw new InvalidMessageException("The message has no body");
        }
        List<String> problems = new ArrayList<>();
        UUID providerId = uuid(message.providerId(), problems);
        String companyName = message.companyName() == null ? "" : message.companyName().strip();
        if (companyName.isEmpty()) {
            problems.add("companyName is required");
        } else if (companyName.length() > COMPANY_NAME_MAX) {
            problems.add("companyName is longer than " + COMPANY_NAME_MAX + " characters");
        }
        Optional<ProviderType> providerType = providerType(message.providerType());
        if (providerType.isEmpty()) {
            problems.add("providerType must be one of RESORT, HOTEL, MOTEL_HOSTEL, HOMESTAY");
        }
        String logoUrl = logoUrl(message.logoUrl(), problems);
        if (message.version() == null || message.version() < 1) {
            problems.add("version must be a whole number of at least 1");
        }
        if (!problems.isEmpty()) {
            throw new InvalidMessageException(String.join("; ", problems));
        }
        return new ProviderSummary(providerId, companyName, providerType.get(), logoUrl, message.version());
    }

    private static UUID uuid(String value, List<String> problems) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException ex) {
            problems.add("providerId must be a UUID");
            return null;
        }
    }

    // Flows sends the code; the label ("Motel/Hostel") is taken too, as the frontend contract shows it
    private static Optional<ProviderType> providerType(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String typed = value.strip();
        return Arrays.stream(ProviderType.values())
            .filter(type -> type.name().equalsIgnoreCase(typed) || type.label().equalsIgnoreCase(typed))
            .findFirst();
    }

    // A logo is shown in browsers, so only a public web address is kept; none is fine
    private static String logoUrl(String value, List<String> problems) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String url = value.strip();
        try {
            URI uri = URI.create(url);
            boolean web = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
            if (!web || uri.getHost() == null || url.length() > LOGO_URL_MAX) {
                problems.add("logoUrl must be an http or https address of at most " + LOGO_URL_MAX + " characters");
            }
        } catch (IllegalArgumentException ex) {
            problems.add("logoUrl must be an http or https address of at most " + LOGO_URL_MAX + " characters");
        }
        return url;
    }
}
