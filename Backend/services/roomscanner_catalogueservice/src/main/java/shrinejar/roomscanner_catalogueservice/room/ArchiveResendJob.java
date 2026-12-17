package shrinejar.roomscanner_catalogueservice.room;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the B5 archive re-request every minute. The due times come from the database, so a restart neither
 * resends early nor skips a room, and the row locks let several instances run it at once.
 */
@Component
@ConditionalOnProperty("app.archive.resend-enabled")
class ArchiveResendJob {

    private final ArchiveResendApi archiveResendApi;

    ArchiveResendJob(ArchiveResendApi archiveResendApi) {
        this.archiveResendApi = archiveResendApi;
    }

    @Scheduled(fixedDelayString = "${app.archive.check-every-ms}", initialDelayString = "${app.archive.check-every-ms}")
    void resendDueArchiveRequests() {
        archiveResendApi.resendDueArchiveRequests();
    }
}
