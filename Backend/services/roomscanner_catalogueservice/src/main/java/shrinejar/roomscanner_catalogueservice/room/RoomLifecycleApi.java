package shrinejar.roomscanner_catalogueservice.room;

import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.event.RoomClosedMessage;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomSellableMessage;

/**
 * Applies Booking and payment's replies to the room lifecycle. Called by BookingReplyListener for the replies on
 * Kafka, and by the dev-only simulator in local testing. Both are safe to repeat: a duplicate or stale message
 * changes nothing and returns false.
 */
public interface RoomLifecycleApi {

    /** B2: room.sellable. Accepted makes a DRAFT room ACTIVE; refused keeps it DRAFT with the reason. */
    boolean onRoomSellable(RoomSellableMessage message);

    /** B3: room.closed. Moves an ARCHIVE_PENDING room to the archive when the requestId matches its open request. */
    boolean onRoomClosed(RoomClosedMessage message);

    /** The open archive request of a room in ARCHIVE_PENDING, if any. */
    Optional<UUID> openArchiveRequest(UUID roomId);
}
