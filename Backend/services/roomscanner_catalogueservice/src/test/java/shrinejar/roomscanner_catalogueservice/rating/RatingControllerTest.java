package shrinejar.roomscanner_catalogueservice.rating;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import shrinejar.roomscanner_catalogueservice.rating.dto.RatingScope;
import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** Real HTTP handling around a mock service; RatingKafkaTest has the replies with ratings in them. */
@WebMvcTest(RatingController.class)
class RatingControllerTest {

    private static final UUID PROVIDER = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RatingInternalApi ratingInternalApi;

    @Test
    void readsACommaSeparatedScopeAndAnswers503WhenCpCannotGiveTheRatings() throws Exception {
        when(ratingInternalApi.statistics(any(), any(), any())).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/ratings?scope=OVERALL,ROOM&commentsCursor=abc").header(ProviderIdHeader.NAME, PROVIDER))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("RATINGS_UNAVAILABLE"))
            .andExpect(jsonPath("$.message").value("Ratings are unavailable right now."))
            .andExpect(jsonPath("$.details").isEmpty());

        verify(ratingInternalApi).statistics(PROVIDER, Set.of(RatingScope.OVERALL, RatingScope.ROOM), "abc");
    }

    @ParameterizedTest
    @CsvSource({ "scope=STARS, scope", "scope=, scope", "commentsCursor=, commentsCursor" })
    void refusesAParameterItCannotUseWithoutAskingCp(String query, String field) throws Exception {
        mockMvc.perform(get("/api/v1/ratings?" + query).header(ProviderIdHeader.NAME, PROVIDER))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.details[0].field").value(field));

        verifyNoInteractions(ratingInternalApi);
    }

    @Test
    void anOldCursorIs400() throws Exception {
        when(ratingInternalApi.statistics(any(), any(), any())).thenThrow(new BadParameterException("commentsCursor", "Start again"));

        mockMvc.perform(get("/api/v1/ratings?commentsCursor=old").header(ProviderIdHeader.NAME, PROVIDER))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.details[0].field").value("commentsCursor"));
    }

    @Test
    void needsToKnowWhoIsAsking() throws Exception {
        mockMvc.perform(get("/api/v1/ratings")).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
