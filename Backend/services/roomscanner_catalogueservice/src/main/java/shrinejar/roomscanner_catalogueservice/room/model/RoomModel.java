package shrinejar.roomscanner_catalogueservice.room.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;

/** One row of room_listing joined with its room_identity, plus the type of provider that owns it (may be unknown). */
public record RoomModel(
    UUID roomId,
    UUID branchId,
    UUID providerId,
    String name,
    String roomType,
    int capacity,
    RoomStatus status,
    String draftReason,
    UUID archiveRequestId,
    int archiveAttempts,
    int version,
    ProviderType providerType,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt) {}
