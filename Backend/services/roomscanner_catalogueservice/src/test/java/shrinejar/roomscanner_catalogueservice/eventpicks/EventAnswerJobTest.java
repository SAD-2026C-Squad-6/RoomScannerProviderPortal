package shrinejar.roomscanner_catalogueservice.eventpicks;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.eventpicks.dto.FavouritedEvent;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class EventAnswerJobTest {

    @Mock
    private EventInboxApi eventInboxApi;

    @Mock
    private EventPicksApi eventPicksApi;

    @InjectMocks
    private EventAnswerJob job;

    private static FavouritedEvent event(String cityId) {
        return new FavouritedEvent("m-" + cityId, "c-" + cityId,
            JsonMapper.builder().build().readTree("{\"eventId\": \"e\", \"cityId\": \"" + cityId + "\"}"), 1, null);
    }

    @Test
    void worksThroughEveryDueEventEvenWhenOneFails() {
        FavouritedEvent broken = event("broken");
        FavouritedEvent silent = event("silent");
        FavouritedEvent fine = event("fine");
        when(eventInboxApi.claimDue()).thenReturn(Optional.of(broken), Optional.of(silent), Optional.of(fine), Optional.empty());
        when(eventPicksApi.picksFor("broken")).thenThrow(new IllegalStateException("database down"));
        when(eventPicksApi.picksFor("silent")).thenReturn(Optional.empty());
        when(eventPicksApi.picksFor("fine")).thenReturn(Optional.of(List.of()));

        job.answerDueEvents();

        verify(eventInboxApi).attemptFailed(broken);
        verify(eventInboxApi).attemptFailed(silent);
        verify(eventInboxApi).answer(fine, List.of());
        verify(eventInboxApi, never()).attemptFailed(fine);
    }
}
