package shrinejar.roomscanner_bookingservice.shared;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedRuntimeException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import shrinejar.roomscanner_bookingservice.shared.dto.FieldError;

@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // Some fields of the request body have problems
    @ExceptionHandler(FieldErrorsException.class)
    ProblemDetail handleRejectedFields(FieldErrorsException ex) {
        // The response lists the errors by field name
        Map<String, FieldError> errors = new LinkedHashMap<>();
        for (FieldError error : ex.getErrors()) {
            errors.put(error.field(), error);
        }

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
        problem.setProperty("code", "INVALID_REQUEST");
        problem.setProperty("errors", errors);
        return problem;
    }

    // The request is fine, but cannot be done now
    @ExceptionHandler(RefusalException.class)
    ProblemDetail handleRefusal(RefusalException ex) {
        ProblemDetail problem = problem(ex.getStatus(), ex.getCode(), ex.getMessage());
        if (ex.getCurrent() != null) {
            problem.setProperty("current", ex.getCurrent());
        }
        return problem;
    }

    // The request body could not be parsed
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
        HttpMessageNotReadableException ex,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        return ResponseEntity.badRequest().body(problem(
            HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
            "The request body is not valid JSON or has a field with the wrong type. See the API documentation for the expected format."));
    }

    // A database or Redis cannot be reached or did not answer in time. The request itself is fine, so it can be
    // sent again later, and the API Gateway's circuit breaker can tell an outage from a bug
    @ExceptionHandler({DataAccessResourceFailureException.class, TransientDataAccessException.class, CannotCreateTransactionException.class})
    ProblemDetail handleUnavailable(NestedRuntimeException ex) {
        log.warn("A database or Redis is unavailable: {}", ex.toString());
        return problem(
            HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
            "The service is temporarily unavailable. Please try again later.");
    }

    // Catch all remaining exceptions that have no explicit handler
    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return problem(
            HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL",
            "Internal server error occurred. Please try again later.");
    }

    // Spring's own refusals, e.g. an ID in the path that is not a UUID, get a code too
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
        Exception ex,
        Object body,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            problem.setProperty("code", status.value() == 404 ? "NOT_FOUND" : "INVALID_REQUEST");
        }
        return response;
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
