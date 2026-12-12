package shrinejar.roomscanner_catalogueservice.room.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;

/**
 * A room for the provider frontend (C8): content, lifecycle status and the version the next edit must send.
 * Price, package, base quantity and free rooms come from Booking's Availability Read Model, which this
 * service does not read yet; priceStatus says what to show instead. An archived room has no priceStatus,
 * because its price is never shown, and is the only one with archivedAt.
 */
public record RoomView(
    UUID roomId,
    UUID branchId,
    String name,
    String roomType,
    int capacity,
    RoomStatus status,
    String draftReason,
    int version,
    List<String> amenities,
    List<ImageSummary> images,
    PriceStatus priceStatus,
    OffsetDateTime archivedAt) {}
