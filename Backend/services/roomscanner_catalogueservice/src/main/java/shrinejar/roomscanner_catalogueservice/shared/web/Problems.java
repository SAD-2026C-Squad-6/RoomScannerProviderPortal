package shrinejar.roomscanner_catalogueservice.shared.web;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/** Error body: RFC 9457 ProblemDetail plus an "errors" map of field -> {code, message}, as in the Account Service. */
public final class Problems {

    private Problems() {}

    public static ResponseEntity<ProblemDetail> of(HttpStatus status, String detail, Map<String, FieldError> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        if (errors != null && !errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        return ResponseEntity.status(status).body(problem);
    }
}
