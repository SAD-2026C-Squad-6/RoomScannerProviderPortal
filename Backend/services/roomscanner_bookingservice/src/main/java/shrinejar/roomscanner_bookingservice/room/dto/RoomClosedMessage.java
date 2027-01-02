package shrinejar.roomscanner_bookingservice.room.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

/** room.closed, the answer to room.archive-requested, with the requestId it answers. */
public record RoomClosedMessage(
    UUID roomId,
    UUID requestId,
    OffsetDateTime closedAt) {}
