package shrinejar.roomscanner_catalogueservice.room;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.room.model.PendingArchive;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionLog;

/**
 * B5 archive re-request (development guide, "Scheduled jobs"). A room waiting for room.closed is asked again every
 * 5 minutes with the same requestId, so Booking and payment closes it once (R11). After 3 re-requests with no
 * answer a person is told with ARCHIVE_STUCK, and it is asked hourly from then on. The room stays out of search
 * meanwhile, and the provider sees "Archiving". Resends go through the outbox like the first request, so they keep
 * their order after it (R4).
 */
@Service
class ArchiveResendService implements ArchiveResendApi {

    static final int BATCH_SIZE = 100;

    private static final Logger log = LoggerFactory.getLogger(ArchiveResendService.class);

    private final RoomRepository roomRepository;
    private final RoomEventRecorder roomEventRecorder;
    private final AttentionLog attentionLog;
    private final int maxAttempts;
    private final Duration wait;
    private final Duration stuckWait;

    ArchiveResendService(
        RoomRepository roomRepository,
        RoomEventRecorder roomEventRecorder,
        AttentionLog attentionLog,
        @Value("${app.archive.resend-attempts}") int maxAttempts,
        @Value("${app.archive.resend-after}") Duration wait,
        @Value("${app.archive.stuck-resend-after}") Duration stuckWait) {
        this.roomRepository = roomRepository;
        this.roomEventRecorder = roomEventRecorder;
        this.attentionLog = attentionLog;
        this.maxAttempts = maxAttempts;
        this.wait = wait;
        this.stuckWait = stuckWait;
    }

    @Override
    @Transactional
    public int resendDueArchiveRequests() {
        for (PendingArchive stuck : roomRepository.markStuck(maxAttempts, wait)) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("roomId", stuck.roomId());
            details.put("requestId", stuck.requestId());
            details.put("pendingSince", stuck.requestedAt());
            details.put("attempts", stuck.attempts());
            attentionLog.raise(AttentionCode.ARCHIVE_STUCK, details);
        }

        List<PendingArchive> due = roomRepository.lockDueResends(maxAttempts, wait, stuckWait, BATCH_SIZE);
        for (PendingArchive room : due) {
            roomEventRecorder.recordArchiveRequested(room.roomId(), room.providerId(), room.requestId());
            roomRepository.markResent(room.roomId());
            log.info("Asked Booking and payment again to close room {} (request {}, re-request {})",
                room.roomId(), room.requestId(), room.attempts() + 1);
        }
        return due.size();
    }
}
