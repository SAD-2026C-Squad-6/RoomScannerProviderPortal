package shrinejar.roomscanner_catalogueservice.shared.web;

import java.util.Map;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/**
 * Error body: RFC 9457 ProblemDetail plus the guide's error "code", an optional "errors" map of
 * field -> {code, message}, and for STATE_CONFLICT the record's current data in "current".
 */
public final class Problems {

    private Problems() {}

    public static ResponseEntity<ProblemDetail> of(ErrorCode code, String detail, Map<String, FieldError> errors) {
        return of(code, detail, errors, null);
    }

    public static ResponseEntity<ProblemDetail> of(ErrorCode code, String detail, Map<String, FieldError> errors, Object current) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setProperty("code", code.name());
        if (errors != null && !errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        if (current != null) {
            problem.setProperty("current", current);
        }
        return ResponseEntity.status(code.status()).body(problem);
    }
}
