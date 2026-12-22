package shrinejar.roomscanner_catalogueservice.room.dto;

import java.util.List;
import java.util.UUID;

/**
 * Body of the create-room request (C3). Room content is stored here; "sellable" is passed on to Booking and
 * payment in room.created and not stored.
 */
public record RoomForm(
    String name,
    String roomType,
    Integer capacity,
    List<String> amenities,
    SellableForm sellable) {

    /** The optional packageId is one of the provider's discount packages. */
    public record SellableForm(Money nightlyRate, Integer baseQuantity, UUID packageId) {}

    /** amount is in whole cents. */
    public record Money(Long amount, String currency) {}
}
