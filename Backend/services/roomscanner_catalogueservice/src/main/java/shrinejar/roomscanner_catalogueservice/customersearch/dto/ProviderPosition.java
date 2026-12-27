package shrinejar.roomscanner_catalogueservice.customersearch.dto;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a provider stands in the results: best score first, then name A to Z ignoring case and accents, then
 * providerId. A page's cursor is its last provider's position, so the next page starts right after it whatever was
 * added or removed meanwhile. CP gets it as opaque text.
 *
 * @param searchName the name as search compares it: lower case, no accents, only letters, digits and spaces
 */
public record ProviderPosition(int score, String searchName, UUID providerId) implements Comparable<ProviderPosition> {

    private static final Comparator<ProviderPosition> ORDER = Comparator.comparingInt(ProviderPosition::score).reversed()
        .thenComparing(ProviderPosition::searchName)
        .thenComparing(position -> position.providerId().toString());

    @Override
    public int compareTo(ProviderPosition other) {
        return ORDER.compare(this, other);
    }

    public String toCursor() {
        String text = score + "|" + providerId + "|" + searchName;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Empty when the text is not a cursor of ours. */
    public static Optional<ProviderPosition> fromCursor(String cursor) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", 3);
            return parts.length == 3
                ? Optional.of(new ProviderPosition(Integer.parseInt(parts[0]), parts[2], UUID.fromString(parts[1])))
                : Optional.empty();
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
