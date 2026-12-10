package shrinejar.roomscanner_catalogueservice.room.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** What the provider frontend gets back for a room. */
public record RoomView(
    UUID roomId,
    UUID branchId,
    String name,
    String roomType,
    long nightlyRate,
    String currency,
    int capacity,
    int baseQuantity,
    String status,
    List<String> amenities,
    UUID packageId,
    OffsetDateTime updatedAt) {}
