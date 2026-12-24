package shrinejar.roomscanner_catalogueservice.partner;

import java.util.List;

/**
 * A request that was answered with an error. {@link PartnerClient} throws it when CP refuses ours; a
 * {@link PartnerRequestHandler} throws it to refuse CP's.
 */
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
