package shrinejar.roomscanner_catalogueservice.room.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.SellableSnapshot;

/**
 * One opened room (C8): the room plus what it sells for, from Booking and payment's Availability Read Model. When
 * the room is not on sale yet (DRAFT), is being archived, or the read model has nothing or does not answer,
 * "sellable" is null and "sellableStatus" says UNAVAILABLE; otherwise "sellableStatus" is left out.
 */
public record RoomDetail(
    @JsonUnwrapped RoomView room,
    SellableSnapshot sellable,
    @JsonInclude(JsonInclude.Include.NON_NULL) String sellableStatus) {

    public static RoomDetail of(RoomView room, SellableSnapshot sellable) {
        return new RoomDetail(room, sellable, sellable == null ? "UNAVAILABLE" : null);
    }

    public static RoomDetail withoutSellable(RoomView room) {
        return of(room, null);
    }
}
