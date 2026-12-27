package shrinejar.roomscanner_catalogueservice.shared.dto;

import java.util.List;
import java.util.UUID;

/** What the Catalogue knows about a room on sale, for search results. Prices and free rooms come from the read model. */
public record RoomContent(
    UUID roomId,
    UUID branchId,
    String branchName,
    String branchAddress,
    String cityId,
    String cityName,
    String name,
    RoomType roomType,
    int capacity,
    List<Amenity> amenities) {}
