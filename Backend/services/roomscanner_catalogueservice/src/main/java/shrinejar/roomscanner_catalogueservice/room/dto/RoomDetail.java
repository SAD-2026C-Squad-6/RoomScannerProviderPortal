package shrinejar.roomscanner_catalogueservice.room.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

/**
 * One opened room: the room plus its price, quantity and discount from Booking's Availability Read Model. This
 * service does not read that yet (#113), so "sellable" is always null and "sellableStatus" says UNAVAILABLE.
 */
public record RoomDetail(
    @JsonUnwrapped RoomView room,
    Object sellable,
    String sellableStatus) {

    public static RoomDetail withoutSellable(RoomView room) {
        return new RoomDetail(room, null, "UNAVAILABLE");
    }
}
