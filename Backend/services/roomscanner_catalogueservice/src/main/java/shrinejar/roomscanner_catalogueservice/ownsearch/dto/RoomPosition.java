package shrinejar.roomscanner_catalogueservice.ownsearch.dto;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Comparator;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;

/**
 * Where a room stands in the results: best score first, then roomId. A page's cursor is its last room's position, so
 * the next page starts right after it whatever was added or removed meanwhile. Clients get it as opaque text.
 */
public record RoomPosition(int score, UUID roomId) implements Comparable<RoomPosition> {

    private static final Comparator<RoomPosition> ORDER = Comparator.comparingInt(RoomPosition::score).reversed()
        .thenComparing(position -> position.roomId().toString());

    @Override
    public int compareTo(RoomPosition other) {
        return ORDER.compare(this, other);
    }

    public String toCursor() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((score + "|" + roomId).getBytes(StandardCharsets.UTF_8));
    }

    public static RoomPosition fromCursor(String cursor) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", 2);
            return new RoomPosition(Integer.parseInt(parts[0]), UUID.fromString(parts[1]));
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ex) {
            throw new BadParameterException("cursor", "Send the nextCursor of the previous page, or leave it out");
        }
    }
}
