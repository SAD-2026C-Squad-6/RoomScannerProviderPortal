package shrinejar.roomscanner_catalogueservice.shared.dto;

import java.util.Arrays;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Provider types agreed with the Customer Portal (development guide, "Fixed codes"). The database stores the
 * name; the API shows the label, which the contract calls the provider category.
 */
public enum ProviderType {
    RESORT("Resort"),
    HOTEL("Hotel"),
    MOTEL_HOSTEL("Motel/Hostel"),
    HOMESTAY("Homestay");

    private final String label;

    ProviderType(String label) {
        this.label = label;
    }

    @JsonValue
    public String label() {
        return label;
    }

    /** The type with exactly this label, as a client of the API sends it. */
    public static Optional<ProviderType> fromLabel(String label) {
        return Arrays.stream(values()).filter(type -> type.label.equals(label)).findAny();
    }
}
