package shrinejar.roomscanner_catalogueservice.shared.event;

import java.time.OffsetDateTime;
import java.util.UUID;

/** room.closed from Booking and payment (B3): finishes C7 when requestId matches the room's open archive request. */
public record RoomClosedMessage(
    UUID roomId,
    UUID requestId,
    OffsetDateTime closedAt) {}
