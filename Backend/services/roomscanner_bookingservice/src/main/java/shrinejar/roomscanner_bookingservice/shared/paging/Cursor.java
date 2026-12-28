package shrinejar.roomscanner_bookingservice.shared.paging;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/**
 * The last row of a page: the value the list is sorted by, and the ID for rows where that is the same. The next page
 * starts after this pair, so rows added meanwhile cannot make it skip or repeat others. Clients get it as opaque text.
 */
public record Cursor(String sortValue, UUID id) {

    public String encode() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((sortValue + "|" + id).getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException when the text is not a cursor */
    public static Cursor decode(String text) {
        String[] parts = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8).split("\\|", 2);
        if (parts.length < 2) {
            throw new IllegalArgumentException("Not a cursor");
        }
        return new Cursor(parts[0], UUID.fromString(parts[1]));
    }
}
