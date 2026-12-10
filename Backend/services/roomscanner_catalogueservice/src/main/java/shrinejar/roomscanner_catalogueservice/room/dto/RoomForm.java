package shrinejar.roomscanner_catalogueservice.room.dto;

import java.util.List;

/**
 * Body of create/update room requests (CAT-3, CAT-4).
 * nightlyRate is in minor units (cents; whole dong for VND).
 * On update, a null status or amenities list keeps the room's current value.
 */
public record RoomForm(
    String name,
    String roomType,
    Long nightlyRate,
    String currency,
    Integer capacity,
    Integer baseQuantity,
    String status,
    List<String> amenities) {}
