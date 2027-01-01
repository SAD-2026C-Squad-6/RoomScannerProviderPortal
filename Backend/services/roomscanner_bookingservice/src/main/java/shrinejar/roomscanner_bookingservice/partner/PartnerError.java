package shrinejar.roomscanner_bookingservice.partner;

import java.util.List;

/** The contract's error object: what went wrong and, for a wrong request, which fields. */
public record PartnerError(String code, String message, List<Detail> details) {

    /** A field is missing or wrong (contract, "Error codes"). */
    public static final String INVALID_REQUEST = "INVALID_REQUEST";
    public static final String NOT_FOUND = "NOT_FOUND";
    /** The first day of the stay has started, so the customer can no longer cancel. */
    public static final String CANCELLATION_CLOSED = "CANCELLATION_CLOSED";
    /** A fault on our side, e.g. the database is down. Asking again later may work. */
    public static final String INTERNAL = "INTERNAL";

    /** Not enough rooms are free on every night. Not in the contract yet: to agree with CP. */
    public static final String SOLD_OUT = "SOLD_OUT";

    public PartnerError {
        details = details == null ? List.of() : List.copyOf(details);
    }

    public record Detail(String field, String issue) {}
}
