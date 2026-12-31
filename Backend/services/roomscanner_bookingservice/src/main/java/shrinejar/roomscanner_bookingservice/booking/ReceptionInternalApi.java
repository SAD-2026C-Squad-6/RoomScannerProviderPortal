package shrinejar.roomscanner_bookingservice.booking;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingCounts;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingDetail;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingFilter;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingSummary;
import shrinejar.roomscanner_bookingservice.shared.dto.Page;

/**
 * What a provider's receptionist does with its bookings. A booking of another provider is refused as not found, and an
 * action that the booking's status does not allow as a conflict that carries the booking as it is now.
 */
interface ReceptionInternalApi {

    /** @param cursor the nextCursor of the page before, or null for the first page */
    Page<BookingSummary> list(UUID providerId, BookingFilter filter, String cursor, Integer limit);

    /** @param branchId null counts all branches */
    BookingCounts count(UUID providerId, UUID branchId);

    BookingDetail get(UUID providerId, UUID bookingId);

    /** Confirms a waiting booking. It already holds its rooms, so nothing has to be free. */
    BookingDetail approve(UUID providerId, UUID bookingId);

    /** Puts a completed or cancelled booking away from the lists. Doing it again changes nothing. */
    BookingDetail archive(UUID providerId, UUID bookingId);

    /** Puts a booking back in its list. Doing it again changes nothing. */
    BookingDetail unarchive(UUID providerId, UUID bookingId);
}
