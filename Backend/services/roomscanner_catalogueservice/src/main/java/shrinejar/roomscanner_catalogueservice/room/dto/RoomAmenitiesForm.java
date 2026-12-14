package shrinejar.roomscanner_catalogueservice.room.dto;

import java.util.List;

/** Body of the edit-amenities request (C6): the room's full amenity set, plus the version last read (R7). */
public record RoomAmenitiesForm(
    Integer version,
    List<String> amenities) {}
