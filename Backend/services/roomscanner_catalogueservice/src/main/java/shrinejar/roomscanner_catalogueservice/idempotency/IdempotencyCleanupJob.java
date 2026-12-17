package shrinejar.roomscanner_catalogueservice.idempotency;

import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** B5 step 4: deletes expired keys once a day. Safe when several instances run it at the same time. */
@Component
class IdempotencyCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyCleanupJob.class);

    private final IdempotencyRepository idempotencyRepository;

    IdempotencyCleanupJob(IdempotencyRepository idempotencyRepository) {
        this.idempotencyRepository = idempotencyRepository;
    }

    @Scheduled(cron = "${app.idempotency.cleanup-cron}", zone = "Asia/Ho_Chi_Minh")
    void deleteExpiredKeys() {
        log.info("Deleted {} expired idempotency keys", idempotencyRepository.deleteExpired(OffsetDateTime.now()));
    }
}
