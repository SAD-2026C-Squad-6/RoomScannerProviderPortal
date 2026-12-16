package shrinejar.roomscanner_catalogueservice.shared.paging;

import java.util.List;
import java.util.function.Function;

/** One page of a list. "nextCursor" is null on the last page. */
public record CursorPage<T>(List<T> items, String nextCursor) {

    /** @param rows what was read with {@link PageRequest#rowsToRead()} */
    public static <T> CursorPage<T> of(List<T> rows, PageRequest page, Function<T, Cursor> cursorOf) {
        if (rows.size() <= page.limit()) {
            return new CursorPage<>(rows, null);
        }
        List<T> items = rows.subList(0, page.limit());
        return new CursorPage<>(items, cursorOf.apply(items.getLast()).encode());
    }
}
