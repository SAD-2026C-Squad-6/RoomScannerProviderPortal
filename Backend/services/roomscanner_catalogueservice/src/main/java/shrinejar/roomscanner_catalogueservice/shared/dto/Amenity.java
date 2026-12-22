package shrinejar.roomscanner_catalogueservice.shared.dto;

/**
 * The four fixed room amenities of PP-ROOM-S06, also used as search service filters (PP-SEARCH-S01 asks for at
 * least four). Must match the ck_amenity_code constraint (V9.1 migration).
 */
public enum Amenity {
    FREE_WIFI("Free Wi-Fi"),
    KITCHEN("Kitchen"),
    WASHING_MACHINE("Washing machine"),
    PETS_ALLOWED("Pets allowed");

    private final String label;

    Amenity(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
