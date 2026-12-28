package shrinejar.roomscanner_bookingservice.shared;

import java.util.List;

import org.springframework.http.HttpStatus;

import shrinejar.roomscanner_bookingservice.shared.dto.FieldError;

/** Some fields of a request have problems. Each kind of refusal gets its own method here. */
public class FieldErrorsException extends RuntimeException {

    private final HttpStatus status;
    private final List<FieldError> errors;

    private FieldErrorsException(HttpStatus status, String detail, List<FieldError> errors) {
        super(detail);
        this.status = status;
        this.errors = errors;
    }

    public static FieldErrorsException invalid(List<FieldError> errors) {
        return new FieldErrorsException(HttpStatus.BAD_REQUEST, "Some fields are invalid.", errors);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public List<FieldError> getErrors() {
        return errors;
    }
}
