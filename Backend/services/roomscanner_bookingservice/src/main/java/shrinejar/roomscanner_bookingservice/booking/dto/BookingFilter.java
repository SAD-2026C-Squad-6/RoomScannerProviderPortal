package shrinejar.roomscanner_bookingservice.booking.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Which bookings to list. Null leaves a filter out. "term" is words of the guest's name or the booking reference;
 * "from" and "to" keep the stays with a night from "from" up to, not including, "to".
 */
public record BookingFilter(
    StayStatus status,
    Boolean archived,
    UUID branchId,
    UUID roomId,
    String term,
    LocalDate from,
    LocalDate to) {

    public static BookingFilter ofRoom(UUID roomId) {
        return new BookingFilter(null, null, null, roomId, null, null, null);
    }
}
