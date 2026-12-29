package shrinejar.roomscanner_bookingservice.shared.enums;

/** Why a paid order was not booked. */
public enum RejectReason {
    SOLD_OUT,
    WRONG_AMOUNT,
    QUOTE_EXPIRED,
    /** Booking read the order when the stay was already over, for example after a database was down. */
    STAY_OVER,
    /** Another payment already booked this quote. */
    QUOTE_USED,
    /** The room was closed after the quote. */
    OFF_SALE
}
