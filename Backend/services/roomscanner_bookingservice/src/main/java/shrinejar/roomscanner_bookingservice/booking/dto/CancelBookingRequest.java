package shrinejar.roomscanner_bookingservice.booking.dto;

/** The receptionist's own note about why a booking is declined or cancelled. Null when there is none. */
public record CancelBookingRequest(String reason) {}
