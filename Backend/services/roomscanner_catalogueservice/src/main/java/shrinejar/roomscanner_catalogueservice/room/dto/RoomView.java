package shrinejar.roomscanner_catalogueservice.room.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;

/**
 * A room for the provider frontend (C8): content, lifecycle status and the version the next edit must send.
 * "statusReason" says why Booking and payment refused a draft. "providerCategory" is null until the provider's
 * profile has arrived from the Account Service.
 */
public record RoomView(
    UUID roomId,
    UUID branchId,
    String name,
    String roomType,
    int capacity,
    List<String> amenities,
    List<ImageSummary> images,
    RoomStatus status,
    String statusReason,
    ProviderType providerCategory,
    int version,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt) {}
