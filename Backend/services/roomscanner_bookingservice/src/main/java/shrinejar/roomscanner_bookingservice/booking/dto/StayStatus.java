package shrinejar.roomscanner_bookingservice.booking.dto;

/**
 * A booking's status as the receptionist sees it. COMPLETED is not stored: it is a confirmed stay from the day after
 * check-out, in the room's time zone. Rejected orders are not shown, because they never became a booking.
 */
public enum StayStatus {
    PENDING_APPROVAL,
    CONFIRMED,
    COMPLETED,
    CANCELLED
}
