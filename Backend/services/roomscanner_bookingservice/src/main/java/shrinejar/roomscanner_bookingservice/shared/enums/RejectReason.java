package shrinejar.roomscanner_bookingservice.shared.enums;

/** Why a paid order was not booked. */
public enum RejectReason {
    SOLD_OUT,
    WRONG_AMOUNT,
    QUOTE_EXPIRED,
    /** Another payment already booked this quote. */
    QUOTE_USED,
    /** The room was closed after the quote. */
    OFF_SALE
}
