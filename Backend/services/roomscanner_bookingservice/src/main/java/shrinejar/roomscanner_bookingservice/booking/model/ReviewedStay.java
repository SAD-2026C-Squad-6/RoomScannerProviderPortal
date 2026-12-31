package shrinejar.roomscanner_bookingservice.booking.model;

import java.time.LocalDate;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;

/** What decides whether a guest may review a stay. */
public record ReviewedStay(
    UUID providerId,
    String guestId,
    BookingStatus status,
    LocalDate checkIn,
    String timeZone) {}
