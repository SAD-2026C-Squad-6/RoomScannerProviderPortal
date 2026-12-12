package shrinejar.roomscanner_catalogueservice.room.dto;

/**
 * Body of the edit-room request (C4): any of name, roomType, capacity; a missing field keeps its value.
 * version is required: the one the client last read (R7). Price and quantity are edited in Booking and payment.
 */
public record RoomPatchForm(
    Integer version,
    String name,
    String roomType,
    Integer capacity) {}
