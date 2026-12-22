package shrinejar.roomscanner_catalogueservice.shared.paging;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;

/**
 * The last row of a page: lists are ordered by a time and then the id, so the next page starts after this pair.
 * Rows added or removed meanwhile cannot make a page skip or repeat others. Clients get it as opaque text.
 */
public record Cursor(OffsetDateTime time, UUID id) {

    String encode() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((time + "|" + id).getBytes(StandardCharsets.UTF_8));
    }

    static Cursor decode(String text) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8).split("\\|", 2);
            return new Cursor(OffsetDateTime.parse(parts[0]), UUID.fromString(parts[1]));
        } catch (IllegalArgumentException | DateTimeException | ArrayIndexOutOfBoundsException ex) {
            throw new BadParameterException("cursor", "Send the nextCursor of the previous page, or leave it out");
        }
    }
}
