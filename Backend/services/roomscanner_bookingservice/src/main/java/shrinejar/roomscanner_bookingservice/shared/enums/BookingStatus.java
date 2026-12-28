package shrinejar.roomscanner_bookingservice.shared.enums;

public enum BookingStatus {
    /** Paid and holding its rooms, until the receptionist answers. It never expires by itself (PP-BOOK-S02). */
    PENDING_APPROVAL,
    CONFIRMED,
    CANCELLED,
    /** Paid but never booked (see RejectReason). It holds no rooms and the guest is to be paid back. */
    REJECTED
}
