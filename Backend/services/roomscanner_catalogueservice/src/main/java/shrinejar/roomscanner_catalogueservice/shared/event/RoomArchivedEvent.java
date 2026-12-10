package shrinejar.roomscanner_catalogueservice.shared.event;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Payload of {@link Topics#ROOM_ARCHIVED}: the provider deleted the room (PP-ROOM-S04). The room id and
 * its references stay valid; Booking should stop offering the room but keep it for existing bookings.
 */
public record RoomArchivedEvent(
    UUID roomId,
    UUID providerId,
    UUID branchId,
    OffsetDateTime archivedAt) {}
