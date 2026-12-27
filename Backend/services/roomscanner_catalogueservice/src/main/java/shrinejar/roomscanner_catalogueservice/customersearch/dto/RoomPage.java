package shrinejar.roomscanner_catalogueservice.customersearch.dto;

import java.util.List;

/**
 * The reply to {@code catalogue.provider.get}: every matching room at once, so "nextCursor" is always null. CP asked
 * for the field, to read this reply the same way as the search.
 */
public record RoomPage(
    List<RoomResult> rooms,
    String nextCursor) {

    public RoomPage(List<RoomResult> rooms) {
        this(rooms, null);
    }
}
