package shrinejar.roomscanner_bookingservice.shared.dto;

import java.util.List;

/** One page of a list. "nextCursor" is null on the last page. */
public record Page<T>(List<T> items, String nextCursor) {

    // shortcut: the whole list is one page; read by cursor once a provider can have hundreds of rows
    public static <T> Page<T> of(List<T> items) {
        return new Page<>(items, null);
    }
}
