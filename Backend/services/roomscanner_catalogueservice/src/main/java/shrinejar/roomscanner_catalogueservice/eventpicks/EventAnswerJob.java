package shrinejar.roomscanner_catalogueservice.eventpicks;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.eventpicks.dto.FavouritedEvent;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;

/**
 * Works through the stored events, new ones and those whose retry is due (B5), one after another. Waiting for CP's
 * ratings happens here, outside every transaction, so it holds up neither the Kafka listener nor the database.
 */
@Component
@ConditionalOnProperty("app.events.answer-enabled")
class EventAnswerJob {

    private static final Logger log = LoggerFactory.getLogger(EventAnswerJob.class);

    private final EventInboxApi eventInboxApi;
    private final EventPicksApi eventPicksApi;

    EventAnswerJob(EventInboxApi eventInboxApi, EventPicksApi eventPicksApi) {
        this.eventInboxApi = eventInboxApi;
        this.eventPicksApi = eventPicksApi;
    }

    @Scheduled(fixedDelayString = "${app.events.check-every-ms}")
    void answerDueEvents() {
        Optional<FavouritedEvent> due = eventInboxApi.claimDue();
        while (due.isPresent()) {
            FavouritedEvent event = due.get();
            try (Correlation.Scope scope = Correlation.open(event.correlationId())) {
                answer(event);
            }
            due = eventInboxApi.claimDue();
        }
    }

    private void answer(FavouritedEvent event) {
        try {
            eventPicksApi.picksFor(event.cityId())
                .ifPresentOrElse(picks -> eventInboxApi.answer(event, picks), () -> eventInboxApi.attemptFailed(event));
        } catch (RuntimeException ex) {
            log.error("Could not work out the providers for event {}", event.eventId(), ex);
            eventInboxApi.attemptFailed(event);
        }
    }
}
