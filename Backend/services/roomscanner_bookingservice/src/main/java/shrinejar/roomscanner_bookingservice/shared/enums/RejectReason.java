package shrinejar.roomscanner_bookingservice.shared.enums;

/** Why a paid order was not booked. */
public enum RejectReason {
    SOLD_OUT("INSUFFICIENT_AVAILABILITY"),
    WRONG_AMOUNT("AMOUNT_MISMATCH"),
    QUOTE_EXPIRED("QUOTE_EXPIRED"),
    /** Booking read the order when the stay was already over, for example after a database was down. */
    STAY_OVER("QUOTE_EXPIRED"),
    /** Another payment already booked this quote. */
    QUOTE_USED("QUOTE_EXPIRED"),
    /** The room was closed after the quote. */
    OFF_SALE("INSUFFICIENT_AVAILABILITY");

    private final String partnerName;

    RejectReason(String partnerName) {
        this.partnerName = partnerName;
    }

    /** The nearest of the three reasons the contract with the Customer Portal has. */
    public String partnerName() {
        return partnerName;
    }
}
