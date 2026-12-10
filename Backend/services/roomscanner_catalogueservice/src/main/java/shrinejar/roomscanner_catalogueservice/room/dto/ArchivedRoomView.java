package shrinejar.roomscanner_catalogueservice.room.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A deleted room as kept in the archive (PP-ROOM-S04): same id and references, no longer offered. */
public record ArchivedRoomView(
    UUID roomId,
    UUID branchId,
    String name,
    String roomType,
    long nightlyRate,
    String currency,
    int capacity,
    int baseQuantity,
    UUID packageId,
    OffsetDateTime archivedAt) {}
