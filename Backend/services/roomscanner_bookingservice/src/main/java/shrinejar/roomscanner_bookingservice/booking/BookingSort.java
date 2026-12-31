package shrinejar.roomscanner_bookingservice.booking;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.function.Function;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingFilter;
import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;
import shrinejar.roomscanner_bookingservice.booking.model.ReceivedBookingModel;
import shrinejar.roomscanner_bookingservice.shared.paging.Cursor;

/** The order of each list. Bookings with the same value are ordered by their ID, so every page starts at one place. */
enum BookingSort {
    LAST_ARCHIVED_FIRST("archived_at", false, ReceivedBookingModel::archivedAt, OffsetDateTime::parse),
    NEWEST_REQUEST_FIRST("created_at", false, ReceivedBookingModel::createdAt, OffsetDateTime::parse),
    SOONEST_STAY_FIRST("check_in", true, ReceivedBookingModel::checkIn, LocalDate::parse),
    LATEST_STAY_FIRST("check_in", false, ReceivedBookingModel::checkIn, LocalDate::parse);

    private final String column;
    private final boolean ascending;
    private final Function<ReceivedBookingModel, Object> value;
    private final Function<String, Object> parser;

    BookingSort(String column, boolean ascending, Function<ReceivedBookingModel, Object> value, Function<String, Object> parser) {
        this.column = column;
        this.ascending = ascending;
        this.value = value;
        this.parser = parser;
    }

    /** A new waiting request comes first (PP-ROOM-M02), and so does the next guest to arrive. */
    static BookingSort of(BookingFilter filter) {
        if (Boolean.TRUE.equals(filter.archived())) {
            return LAST_ARCHIVED_FIRST;
        }
        if (filter.status() == StayStatus.PENDING_APPROVAL) {
            return NEWEST_REQUEST_FIRST;
        }
        return filter.status() == StayStatus.CONFIRMED ? SOONEST_STAY_FIRST : LATEST_STAY_FIRST;
    }

    Cursor cursorAt(ReceivedBookingModel booking) {
        return new Cursor(value.apply(booking).toString(), booking.bookingId());
    }

    /** @throws java.time.DateTimeException when the cursor comes from a list with another order */
    Object parse(Cursor cursor) {
        return parser.apply(cursor.sortValue());
    }

    String afterCursor() {
        return "(" + column + ", booking_id) " + (ascending ? ">" : "<") + " (:afterValue, CAST(:afterId AS uuid))";
    }

    String orderBy() {
        String direction = ascending ? " ASC" : " DESC";
        return column + direction + ", booking_id" + direction;
    }
}
