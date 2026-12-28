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

    public PartnerError error() {
        return error;
    }
}
