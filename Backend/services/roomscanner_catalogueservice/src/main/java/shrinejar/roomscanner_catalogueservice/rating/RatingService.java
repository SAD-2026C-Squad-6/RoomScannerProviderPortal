package shrinejar.roomscanner_catalogueservice.rating;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.partner.PartnerClient;
import shrinejar.roomscanner_catalogueservice.partner.PartnerException;
import shrinejar.roomscanner_catalogueservice.partner.PartnerUnavailableException;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingScope;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatsRequest;
import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/** P2: the provider's ratings, always fresh from CP (PP-RATING-S01, M01, U01, U02). */
@Service
class RatingService implements RatingInternalApi, RatingExternalApi {

    static final String OPERATION = "rating.stats.get";

    private static final Logger log = LoggerFactory.getLogger(RatingService.class);

    // CP can no longer continue from this cursor: it is broken or expired, or the comments changed since
    private static final Set<String> CURSOR_REFUSED = Set.of("INVALID_CURSOR", "COMMENTS_CHANGED");

    private final PartnerClient partnerClient;
    private final ObjectReader statisticsReader;

    RatingService(PartnerClient partnerClient, JsonMapper jsonMapper) {
        this.partnerClient = partnerClient;
        // A field CP adds later must not break the page; a missing count must not turn into 0
        this.statisticsReader = jsonMapper.readerFor(RatingStatistics.class)
            .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
    }

    @Override
    public Optional<RatingStatistics> overall(UUID providerId) {
        return statistics(providerId, Set.of(RatingScope.OVERALL), null).filter(statistics -> statistics.overall() != null);
    }

    @Override
    public Optional<RatingStatistics> statistics(UUID providerId, Set<RatingScope> scope, String commentsCursor) {
        RatingStatsRequest request = new RatingStatsRequest(providerId, scope == null ? null : List.copyOf(scope), commentsCursor);
        try {
            return read(providerId, partnerClient.ask(OPERATION, providerId.toString(), request));
        } catch (PartnerUnavailableException ex) {
            return Optional.empty();   // already logged by the partner client
        } catch (PartnerException ex) {
            if (commentsCursor != null && CURSOR_REFUSED.contains(ex.error().code())) {
                throw new BadParameterException("commentsCursor", "Leave it out to start again from the newest comments");
            }
            log.warn("CP refused {} for provider {}: {}", OPERATION, providerId, ex.getMessage());
            return Optional.empty();
        }
    }

    private Optional<RatingStatistics> read(UUID providerId, JsonNode data) {
        try {
            RatingStatistics statistics = statisticsReader.readValue(data);
            if (statistics != null && providerId.equals(statistics.providerId())) {
                return Optional.of(statistics);
            }
            log.warn("CP's reply to {} is not about provider {}", OPERATION, providerId);
        } catch (JacksonException ex) {
            log.warn("CP's reply to {} for provider {} does not follow the contract: {}", OPERATION, providerId, ex.getOriginalMessage());
        }
        return Optional.empty();
    }
}
