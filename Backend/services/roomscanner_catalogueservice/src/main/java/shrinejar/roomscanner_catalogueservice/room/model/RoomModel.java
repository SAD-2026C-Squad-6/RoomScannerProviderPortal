package shrinejar.roomscanner_catalogueservice.room.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One row of room_listing joined with its room_identity. */
public record RoomModel(
    UUID roomId,
    UUID branchId,
    UUID packageId,
    String name,
    String roomType,
    long nightlyRate,
    String currency,
    int capacity,
    int baseQuantity,
    String status,
    OffsetDateTime updatedAt) {}
