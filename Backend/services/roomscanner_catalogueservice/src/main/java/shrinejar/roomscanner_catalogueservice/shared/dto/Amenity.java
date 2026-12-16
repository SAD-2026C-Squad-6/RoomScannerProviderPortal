package shrinejar.roomscanner_catalogueservice.shared.dto;

/**
 * Fixed room amenities, also used as search service filters.
 * PP-ROOM-S06 lists the first four; PP-SEARCH-S01 / CP-SEARCH-S02 add the last three.
 * Must match the ck_amenity_code constraint (V3 migration).
 */
public enum Amenity {
    FREE_WIFI("Free Wi-Fi"),
    KITCHEN("Kitchen"),
    WASHING_MACHINE("Washing machine"),
    PETS_ALLOWED("Pets allowed"),
    PRIVATE_BATHROOM("Private bathroom"),
    AIR_CONDITIONING("Air conditioning"),
    DISABLED_FACILITIES("Facilities for disabled guests");

    private final String label;

    Amenity(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
