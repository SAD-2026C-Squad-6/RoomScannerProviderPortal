package shrinejar.roomscanner_catalogueservice.room.dto;

import java.util.List;
import java.util.UUID;

/**
 * Body of the create-room request (C3). Room content is stored here; nightlyPrice (cents), currency (USD),
 * startingQuantity and the optional packageId are passed on to Booking and payment in room.created and not stored.
 */
public record RoomForm(
    UUID branchId,
    String name,
    String roomType,
    Integer capacity,
    List<String> amenities,
    Long nightlyPrice,
    String currency,
    Integer startingQuantity,
    UUID packageId) {}
