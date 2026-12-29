package shrinejar.roomscanner_bookingservice.shared;

import org.springframework.http.HttpStatus;

/** A request that cannot be done now, though its fields are fine. The frontend decides by the code what to show. */
public class RefusalException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final transient Object current;

    private RefusalException(HttpStatus status, String code, String detail, Object current) {
        super(detail);
        this.status = status;
        this.code = code;
        this.current = current;
    }

    /** Also for something of another provider, so its existence is not given away. */
    public static RefusalException notFound(String what) {
        return new RefusalException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found.", null);
    }

    public static RefusalException conflict(String code, String detail) {
        return new RefusalException(HttpStatus.CONFLICT, code, detail, null);
    }

    /** The current one goes along, so the screen can show it. */
    public static RefusalException conflict(String code, String detail, Object current) {
        return new RefusalException(HttpStatus.CONFLICT, code, detail, current);
    }

    /** Changed since the provider loaded it. The current one goes along, so the screen can show it. */
    public static RefusalException outdated(Object current) {
        return conflict("VERSION_CONFLICT", "This was changed in the meantime. Reload it and try again.", current);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Object getCurrent() {
        return current;
    }
}
