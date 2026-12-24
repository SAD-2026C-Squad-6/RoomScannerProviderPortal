package shrinejar.roomscanner_catalogueservice.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.partner.PartnerClient;
import shrinejar.roomscanner_catalogueservice.partner.PartnerException;
import shrinejar.roomscanner_catalogueservice.partner.PartnerUnavailableException;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingScope;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;
import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What is asked of CP, and what becomes of each kind of answer. */
@ExtendWith(MockitoExtension.class)
class RatingServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID PROVIDER = UUID.fromString("d62fcc9a-b1cf-45b0-af13-51c92923ad76");

    @Mock
    private PartnerClient partnerClient;

    private RatingService service;

    @BeforeEach
    void setUp() {
        service = new RatingService(partnerClient, JSON);
    }

    private void cpAnswers(String data) {
        when(partnerClient.ask(any(), any(), any())).thenReturn(JSON.readTree(data));
    }

    private JsonNode asked() {
        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(partnerClient).ask(eq("rating.stats.get"), eq(PROVIDER.toString()), data.capture());
        return JSON.valueToTree(data.getValue());
    }

    private static String noReviews(UUID provider) {
        return """
            {"providerId": "%s", "overall": {"average": null, "count": 0},
             "subcategories": {"service": {"average": null, "count": 0, "feedback": []},
               "friendliness": {"average": null, "count": 0, "feedback": []}, "room": {"average": null, "count": 0, "feedback": []}},
             "totalReviews": 0, "comments": [], "commentsCursor": null}""".formatted(provider);
    }

    @Test
    void asksForEverythingWhenNothingIsNamed() {
        cpAnswers(noReviews(PROVIDER));

        service.statistics(PROVIDER, null, null);

        assertThat(asked()).isEqualTo(JSON.readTree("{\"providerId\": \"" + PROVIDER + "\"}"));
    }

    @Test
    void passesOnTheScopeAndTheCursor() {
        cpAnswers(noReviews(PROVIDER));

        service.statistics(PROVIDER, Set.of(RatingScope.OVERALL), "next-20");

        assertThat(asked()).isEqualTo(JSON.readTree(
            "{\"providerId\": \"" + PROVIDER + "\", \"scope\": [\"OVERALL\"], \"commentsCursor\": \"next-20\"}"));
    }

    @Test
    void otherModulesAskForTheOverallRatingOnly() {
        cpAnswers(noReviews(PROVIDER));

        assertThat(service.overall(PROVIDER)).isPresent();

        assertThat(asked()).isEqualTo(JSON.readTree("{\"providerId\": \"" + PROVIDER + "\", \"scope\": [\"OVERALL\"]}"));
    }

    @Test
    void aReplyWithoutTheOverallRatingIsNoAnswerForThem() {
        cpAnswers("{\"providerId\": \"" + PROVIDER + "\", \"totalReviews\": 3}");

        assertThat(service.overall(PROVIDER)).isEmpty();
    }

    @Test
    void aProviderWithoutReviewsGetsEmptyStatistics() {
        cpAnswers(noReviews(PROVIDER));

        RatingStatistics statistics = service.statistics(PROVIDER, null, null).orElseThrow();

        assertThat(statistics.totalReviews()).isZero();
        assertThat(statistics.overall().average()).isNull();   // not 0, which would read as a bad rating
        assertThat(statistics.comments()).isEmpty();
    }

    @Test
    void aFieldCpAddsLaterIsIgnored() {
        cpAnswers("{\"providerId\": \"" + PROVIDER + "\", \"totalReviews\": 3, \"trend\": \"UP\"}");

        assertThat(service.statistics(PROVIDER, null, null)).hasValueSatisfying(
            statistics -> assertThat(statistics.totalReviews()).isEqualTo(3));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "null",
        "[]",
        "{\"totalReviews\": 3}",                                                                         // about nobody
        "{\"providerId\": \"11111111-1111-1111-1111-111111111111\", \"totalReviews\": 3}",               // another provider
        "{\"providerId\": \"d62fcc9a-b1cf-45b0-af13-51c92923ad76\"}",                                    // no total
        "{\"providerId\": \"d62fcc9a-b1cf-45b0-af13-51c92923ad76\", \"totalReviews\": 3, \"overall\": {\"average\": 4.5}}" })   // no count
    void aReplyThatBreaksTheContractCountsAsUnavailable(String data) {
        cpAnswers(data);

        assertThat(service.statistics(PROVIDER, null, null)).isEmpty();
    }

    @Test
    void aSilentCpMeansUnavailable() {
        when(partnerClient.ask(any(), any(), any())).thenThrow(new PartnerUnavailableException("CP did not answer"));

        assertThat(service.statistics(PROVIDER, null, null)).isEmpty();
    }

    @Test
    void cpsReviewDatabaseBeingDownMeansUnavailable() {
        when(partnerClient.ask(any(), any(), any())).thenThrow(new PartnerException("REVIEW_READ_UNAVAILABLE", "Try later"));

        assertThat(service.statistics(PROVIDER, null, null)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "INVALID_CURSOR", "COMMENTS_CHANGED" })
    void aCursorCpCannotUseIsTheCallersToDrop(String code) {
        when(partnerClient.ask(any(), any(), any())).thenThrow(new PartnerException(code, "Start again"));

        assertThatThrownBy(() -> service.statistics(PROVIDER, null, "old"))
            .isInstanceOfSatisfying(BadParameterException.class, ex -> assertThat(ex.parameter()).isEqualTo("commentsCursor"));
    }
}
