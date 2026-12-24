package shrinejar.roomscanner_catalogueservice.eventpicks;

import java.time.Duration;
import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Forgets answered events after the 7 days agreed with CP. One without an answer is never deleted. */
@Component
class EventInboxCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(EventInboxCleanupJob.class);

    private final EventInboxRepository eventInboxRepository;
    private final Duration keepFor;

    EventInboxCleanupJob(EventInboxRepository eventInboxRepository, @Value("${app.events.keep-for}") Duration keepFor) {
        this.eventInboxRepository = eventInboxRepository;
        this.keepFor = keepFor;
    }

    @Scheduled(cron = "${app.events.cleanup-cron}", zone = "Asia/Ho_Chi_Minh")
    void deleteOldAnswers() {
        log.info("Deleted {} answered events", eventInboxRepository.deleteAnsweredBefore(OffsetDateTime.now().minus(keepFor)));
    }
}
