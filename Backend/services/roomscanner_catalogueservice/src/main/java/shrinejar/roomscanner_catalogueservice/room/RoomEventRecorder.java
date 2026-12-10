package shrinejar.roomscanner_catalogueservice.room;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.discount.DiscountExternalApi;
import shrinejar.roomscanner_catalogueservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.dto.DiscountPackageSummary;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomArchivedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomChangedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

/** Records a listing.room-changed event for a saved room, in the caller's transaction. */
@Component
class RoomEventRecorder {

    private final OutboxExternalApi outboxExternalApi;
    private final DiscountExternalApi discountExternalApi;

    RoomEventRecorder(OutboxExternalApi outboxExternalApi, DiscountExternalApi discountExternalApi) {
        this.outboxExternalApi = outboxExternalApi;
        this.discountExternalApi = discountExternalApi;
    }

    void recordArchived(UUID providerId, UUID roomId, UUID branchId, OffsetDateTime archivedAt) {
        outboxExternalApi.record(Topics.ROOM_ARCHIVED, roomId.toString(),
            new RoomArchivedEvent(roomId, providerId, branchId, archivedAt));
    }

    void recordChanged(UUID providerId, RoomModel room, List<String> amenities) {
        Optional<DiscountPackageSummary> discount = discountExternalApi.findPackage(room.packageId());

        outboxExternalApi.record(Topics.ROOM_CHANGED, room.roomId().toString(), new RoomChangedEvent(
            room.roomId(), providerId, room.branchId(), room.name(), room.roomType(), room.nightlyRate(),
            room.currency(), room.capacity(), room.baseQuantity(), room.status(), amenities,
            room.packageId(),
            discount.map(DiscountPackageSummary::type).orElse(null),
            discount.map(DiscountPackageSummary::value).orElse(null),
            discount.map(DiscountPackageSummary::currency).orElse(null),
            discount.map(DiscountPackageSummary::version).orElse(null),
            room.updatedAt()));
    }
}
