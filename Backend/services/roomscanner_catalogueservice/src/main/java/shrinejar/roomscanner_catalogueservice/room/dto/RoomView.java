package shrinejar.roomscanner_catalogueservice.room.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;

/** What the provider frontend gets back for a room, with its images in display order (PP-ROOM-S05). */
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
    List<ImageSummary> images,
    UUID packageId,
    OffsetDateTime updatedAt) {}
