package shrinejar.roomscanner_bookingservice.partner;

import java.util.List;

/** Refuses a request of the Customer Portal. The error goes back to CP as the reply. */
public class PartnerException extends RuntimeException {

    private final transient PartnerError error;

    public PartnerException(PartnerError error) {
        super(error.code() + ": " + error.message());
        this.error = error;
    }

    public PartnerException(String code, String message) {
        this(new PartnerError(code, message, List.of()));
    }

    /** Also for a booking of somebody else, so its existence is not given away. */
    public static PartnerException unknownBooking() {
        return new PartnerException(PartnerError.NOT_FOUND, "There is no such booking");
    }

    public PartnerError error() {
        return error;
    }
}
