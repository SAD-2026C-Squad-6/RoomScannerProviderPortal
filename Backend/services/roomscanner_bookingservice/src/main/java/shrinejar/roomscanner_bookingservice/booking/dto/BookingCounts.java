package shrinejar.roomscanner_bookingservice.booking.dto;

/** How many bookings each list holds. An archived booking only counts as archived. */
public record BookingCounts(
    long pendingApproval,
    long confirmed,
    long completed,
    long cancelled,
    long archived) {}
