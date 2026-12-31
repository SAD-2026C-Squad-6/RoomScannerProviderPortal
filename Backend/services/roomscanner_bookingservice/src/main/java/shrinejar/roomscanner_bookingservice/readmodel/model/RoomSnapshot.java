package shrinejar.roomscanner_bookingservice.readmodel.model;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;

/**
 * What a room costs and how many of it exist, at one version of the room.
 *
 * @param packageId null without a running discount package, and then packageName and percentOff are too
 */
public record RoomSnapshot(
    UUID roomId,
    String timeZone,
    long nightlyRate,
    String currency,
    int baseQuantity,
    RoomStatus status,
    long version,
    UUID packageId,
    String packageName,
    Integer percentOff) {}
