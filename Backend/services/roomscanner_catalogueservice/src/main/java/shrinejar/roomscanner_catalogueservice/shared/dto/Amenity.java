package shrinejar.roomscanner_catalogueservice.shared.dto;

/**
 * Fixed room amenities, also used as search service filters.
 * PP-ROOM-S06 lists the first four; PP-SEARCH-S01 / CP-SEARCH-S02 add the last three.
 * Must match the ck_amenity_code constraint (V3 migration).
 */
public enum Amenity {
    FREE_WIFI,
    KITCHEN,
    WASHING_MACHINE,
    PETS_ALLOWED,
    PRIVATE_BATHROOM,
    AIR_CONDITIONING,
    DISABLED_FACILITIES
}
