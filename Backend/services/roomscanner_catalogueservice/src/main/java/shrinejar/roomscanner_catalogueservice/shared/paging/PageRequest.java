package shrinejar.roomscanner_catalogueservice.shared.paging;

import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;

/** Which page of a list to read. "after" is null for the first page. */
public record PageRequest(Cursor after, int limit) {

    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 50;

    /** From the "cursor" and "limit" query parameters; both are optional. */
    public static PageRequest of(String cursor, Integer limit) {
        if (limit != null && (limit < 1 || limit > MAX_LIMIT)) {
            throw new BadParameterException("limit", "Send a number from 1 to " + MAX_LIMIT);
        }
        return new PageRequest(cursor == null ? null : Cursor.decode(cursor), limit == null ? DEFAULT_LIMIT : limit);
    }

    /** Rows to read: one more than the page holds, which shows whether another page follows. */
    public int rowsToRead() {
        return limit + 1;
    }

    public OffsetDateTime afterTime() {
        return after == null ? null : after.time();
    }

    public UUID afterId() {
        return after == null ? null : after.id();
    }
}
