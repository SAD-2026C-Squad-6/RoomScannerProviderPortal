package shrinejar.roomscanner_accountservice.shared;

import java.util.List;

import org.springframework.http.HttpStatus;

import shrinejar.roomscanner_accountservice.shared.dto.FieldError;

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

    public static FieldErrorsException conflict(List<FieldError> errors) {
        return new FieldErrorsException(HttpStatus.CONFLICT, "The email or phone number is already registered.", errors);
    }

    // The profile was changed after the provider loaded it
    public static FieldErrorsException outdated() {
        return new FieldErrorsException(HttpStatus.CONFLICT, "The profile was changed in the meantime. Reload it and try again.",
            List.of(new FieldError("version", "OUTDATED", "This is not the latest version")));
    }

    public HttpStatus getStatus() {
        return status;
    }

    public List<FieldError> getErrors() {
        return errors;
    }
}
