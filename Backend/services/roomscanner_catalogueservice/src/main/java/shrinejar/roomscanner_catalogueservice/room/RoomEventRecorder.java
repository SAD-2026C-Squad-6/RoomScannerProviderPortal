package shrinejar.roomscanner_catalogueservice.room;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm.SellableForm;
import shrinejar.roomscanner_catalogueservice.shared.dto.BranchLocation;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomArchiveRequestedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomCreatedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

/**
 * Writes the room lifecycle events to the outbox in the caller's transaction. Both share one topic keyed
 * by roomId, so Booking and payment always sees a room's events in order (R4).
 */
@Component
class RoomEventRecorder {

    private final OutboxExternalApi outboxExternalApi;

    RoomEventRecorder(OutboxExternalApi outboxExternalApi) {
        this.outboxExternalApi = outboxExternalApi;
    }

    void recordCreated(UUID roomId, UUID providerId, BranchLocation location, SellableForm sellable) {
        outboxExternalApi.record(Topics.ROOM_EVENTS, roomId.toString(), new RoomCreatedEvent(
            RoomCreatedEvent.TYPE, roomId, providerId, location.branchId(), location.cityId(),
            location.timeZone(), sellable.nightlyRate().amount(), sellable.nightlyRate().currency(),
            sellable.baseQuantity(), sellable.packageId(),
            OffsetDateTime.now()));
    }

    void recordArchiveRequested(UUID roomId, UUID providerId, UUID requestId) {
        outboxExternalApi.record(Topics.ROOM_EVENTS, roomId.toString(), new RoomArchiveRequestedEvent(
            RoomArchiveRequestedEvent.TYPE, roomId, providerId, requestId, OffsetDateTime.now()));
    }
}
