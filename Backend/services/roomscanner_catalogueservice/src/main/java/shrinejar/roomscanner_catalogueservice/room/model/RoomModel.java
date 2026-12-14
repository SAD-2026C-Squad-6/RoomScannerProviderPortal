package shrinejar.roomscanner_catalogueservice.room.model;

import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;

/** One row of room_listing joined with its room_identity. */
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
    int version) {}
