package shrinejar.roomscanner_catalogueservice.room;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomClosedMessage;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomSellableMessage;

/** B2 room activation and B3 archive confirmations (development guide, "Background flows"). */
@Service
class RoomLifecycleService implements RoomLifecycleApi {

    private static final Logger log = LoggerFactory.getLogger(RoomLifecycleService.class);
    private static final int REASON_MAX = 1000;

    private final RoomRepository roomRepository;

    RoomLifecycleService(RoomRepository roomRepository) {
        this.roomRepository = roomRepository;
    }

    @Override
    @Transactional
    public boolean onRoomSellable(RoomSellableMessage message) {
        if (message == null || message.roomId() == null) {
            return false;
        }
        // Only a DRAFT room changes, so a repeated room.sellable for an ACTIVE room does nothing
        boolean changed;
        if (message.accepted()) {
            changed = roomRepository.activate(message.roomId());
        } else {
            String reason = message.reason() == null || message.reason().isBlank() ? "Refused by Booking and payment" : message.reason();
            changed = roomRepository.refuse(message.roomId(), reason.length() > REASON_MAX ? reason.substring(0, REASON_MAX) : reason);
        }
        if (changed) {
            log.info("Room {} {} by Booking and payment", message.roomId(), message.accepted() ? "activated" : "refused");
        } else {
            log.info("Ignored room.sellable for room {}: not a DRAFT room", message.roomId());
        }
        return changed;
    }

    @Override
    @Transactional
    public boolean onRoomClosed(RoomClosedMessage message) {
        if (message == null || message.roomId() == null || message.requestId() == null) {
            return false;
        }
        OffsetDateTime closedAt = message.closedAt() != null ? message.closedAt() : OffsetDateTime.now();
        // Matches only the room's open request, so a stale or repeated room.closed changes nothing
        Optional<OffsetDateTime> archivedAt = roomRepository.archive(message.roomId(), message.requestId(), closedAt);
        if (archivedAt.isPresent()) {
            log.info("Room {} archived (request {})", message.roomId(), message.requestId());
            return true;
        }
        log.info("Ignored room.closed for room {}: no matching open archive request", message.roomId());
        return false;
    }

    @Override
    public Optional<UUID> openArchiveRequest(UUID roomId) {
        return roomRepository.findById(roomId).map(RoomModel::archiveRequestId);
    }
}
