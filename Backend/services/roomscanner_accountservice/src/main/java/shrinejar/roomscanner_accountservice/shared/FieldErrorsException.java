package shrinejar.roomscanner_accountservice.shared;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.helper.Report;

/** A request rejected because of particular fields. GlobalExceptionHandler turns it into the response. */
public class FieldErrorsException extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, FieldError> errors;

    private FieldErrorsException(HttpStatus status, String detail, Map<String, FieldError> errors) {
        super(detail);
        this.status = status;
        this.errors = errors;
    }

    /** 400: some fields have the wrong format. */
    public static FieldErrorsException invalid(Map<String, FieldError> errors) {
        return new FieldErrorsException(HttpStatus.BAD_REQUEST, "Some fields are invalid.", errors);
    }

    /** 409: the email and/or phone number belong to another account. */
    public static FieldErrorsException occupied(boolean emailTaken, boolean phoneTaken) {
        Map<String, FieldError> errors = new LinkedHashMap<>();

        if (emailTaken) {
            Report.error(errors, "email", "OCCUPIED", "Email has been registered by another account");
        }
        if (phoneTaken) {
            Report.error(errors, "phoneNumber", "OCCUPIED", "Phone number has been registered by another account");
        }

        return new FieldErrorsException(HttpStatus.CONFLICT, "The email or phone number is already registered.", errors);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public Map<String, FieldError> getErrors() {
        return errors;
    }
}
