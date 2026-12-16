package shrinejar.roomscanner_catalogueservice.room.dto;

import java.util.List;

/**
 * Body of the edit-room request (C4, C6): any of name, roomType, capacity and amenities; a missing field keeps
 * its value. amenities is the room's whole new set, and an empty list clears it. version is required: the one
 * the client last read (R7). Price and quantity are edited in Booking and payment.
 */
public record RoomPatchForm(
    Integer version,
    String name,
    String roomType,
    Integer capacity,
    List<String> amenities) {}
