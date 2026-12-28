package shrinejar.roomscanner_catalogueservice.ownsearch.dto;

import java.time.LocalDate;
import java.util.Set;

import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/** The query parameters of a provider's search, as they came in. All of them are optional, so any may be null. */
public record OwnSearchForm(
    String cityId,
    String term,
    String providerType,
    RoomType roomType,
    Set<Amenity> amenities,
    LocalDate checkIn,
    LocalDate checkOut,
    Integer guests,
    String cursor,
    Integer limit) {}
