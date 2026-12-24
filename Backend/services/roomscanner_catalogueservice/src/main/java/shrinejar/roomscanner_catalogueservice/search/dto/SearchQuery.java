package shrinejar.roomscanner_catalogueservice.search.dto;

import java.util.Set;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/**
 * What to search for: the search box and the filters picked beside it. A null cityId, providerId or keyword
 * and an empty filter do not limit the search.
 */
public record SearchQuery(
    String cityId,
    UUID providerId,
    String keyword,
    Set<ProviderType> providerTypes,
    Set<RoomType> roomTypes,
    Set<Amenity> amenities) {}
