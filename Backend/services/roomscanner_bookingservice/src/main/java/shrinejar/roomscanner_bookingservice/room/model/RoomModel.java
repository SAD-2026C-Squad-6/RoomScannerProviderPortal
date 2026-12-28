package shrinejar.roomscanner_bookingservice.room.model;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;

/** A room Booking sells. nightlyRate is in cents; packageId is null without a discount package. */
public record RoomModel(
    UUID roomId,
    UUID providerId,
    UUID branchId,
    String timeZone,
    long nightlyRate,
    String currency,
    int baseQuantity,
    UUID packageId,
    RoomStatus status) {}
