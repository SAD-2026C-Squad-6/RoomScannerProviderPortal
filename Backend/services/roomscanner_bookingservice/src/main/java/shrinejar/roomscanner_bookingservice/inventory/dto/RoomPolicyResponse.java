package shrinejar.roomscanner_bookingservice.inventory.dto;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;

/** A room's price and package. Booking does not know the names of the room and its branch; the Catalogue does. */
public record RoomPolicyResponse(
    UUID roomId,
    UUID branchId,
    Money pricePerNight,
    UUID packageId) {

    public static RoomPolicyResponse of(RoomModel room, UUID packageId) {
        return new RoomPolicyResponse(room.roomId(), room.branchId(), new Money(room.nightlyRate(), room.currency()), packageId);
    }
}
