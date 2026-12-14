package shrinejar.roomscanner_accountservice.shared;

import java.util.Map;

import org.springframework.http.HttpStatus;

import shrinejar.roomscanner_accountservice.shared.dto.FieldError;

public class FieldErrorsException extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, FieldError> errors;

    private FieldErrorsException(HttpStatus status, String detail, Map<String, FieldError> errors) {
        super(detail);
        this.status = status;
        this.errors = errors;
    }

    public static FieldErrorsException invalid(Map<String, FieldError> errors) {
        return new FieldErrorsException(HttpStatus.BAD_REQUEST, "Some fields are invalid.", errors);
    }

    public static FieldErrorsException conflict(Map<String, FieldError> errors) {
        return new FieldErrorsException(HttpStatus.CONFLICT, "The email or phone number is already registered.", errors);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public Map<String, FieldError> getErrors() {
        return errors;
    }
}
