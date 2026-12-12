package shrinejar.roomscanner_catalogueservice.shared.event;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * room.archive-requested (C7), to Booking and payment on {@link Topics#ROOM_EVENTS}. Booking closes the
 * Sellable Room, declines pending bookings and answers room.closed with the same requestId.
 * A resend (B5) keeps the requestId, so Booking closes the room once (R11).
 */
public record RoomArchiveRequestedEvent(
    String type,
    UUID roomId,
    UUID providerId,
    UUID requestId,
    OffsetDateTime occurredAt) {

    public static final String TYPE = "room.archive-requested";
}
