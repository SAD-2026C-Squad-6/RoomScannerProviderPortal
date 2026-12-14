package shrinejar.roomscanner_catalogueservice.shared;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyException;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.Problems;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import tools.jackson.core.JacksonException;

/** Turns framework and unexpected errors into the guide's error replies (a "code" on every error). */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // The request body is not valid JSON, or a field has the wrong type
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
        HttpMessageNotReadableException ex,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        ResponseEntity<Object> response = body(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.status(),
            "The request body is not valid JSON or has a field with the wrong type. See the API documentation for the expected format.");
        wrongField(ex).ifPresent(field -> ((ProblemDetail) response.getBody()).setProperty("errors",
            Map.of(field, new FieldError("INVALID", "The value has the wrong type or format"))));
        return response;
    }

    // The field of the request body that could not be read, when the JSON itself is valid
    private static Optional<String> wrongField(HttpMessageNotReadableException ex) {
        if (!(ex.getCause() instanceof JacksonException cause)) {
            return Optional.empty();
        }
        return cause.getPath().stream().map(JacksonException.Reference::getPropertyName).filter(Objects::nonNull).findFirst();
    }

    // Spring's own errors (unknown path, wrong method or content type) get a "code" too
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
        Exception ex,
        Object body,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
            && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            problem.setProperty("code", codeFor(status).name());
        }
        return response;
    }

    private static ErrorCode codeFor(HttpStatusCode status) {
        if (status.value() == HttpStatus.NOT_FOUND.value()) {
            return ErrorCode.NOT_FOUND;
        }
        return status.is4xxClientError() ? ErrorCode.VALIDATION_FAILED : ErrorCode.INTERNAL;
    }

    // The provider id header is missing. The gateway sets X-Provider-Id after it checks the JWE.
    @Override
    protected ResponseEntity<Object> handleServletRequestBindingException(
        ServletRequestBindingException ex,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        if (ex instanceof MissingRequestHeaderException missing && ProviderIdHeader.NAME.equals(missing.getHeaderName())) {
            return body(ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.status(),
                "The request does not identify the provider. Sign in and try again.");
        }
        return super.handleServletRequestBindingException(ex, headers, status, request);
    }

    // An uploaded file is above the multipart limit, so it never reached the image service
    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
        MaxUploadSizeExceededException ex,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        return body(ErrorCode.FILE_TOO_LARGE, ErrorCode.FILE_TOO_LARGE.status(), "The image is larger than the size limit.");
    }

    // A path variable has the wrong format (e.g. a branch id that is not a UUID)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return body(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.status(),
            "The value of '" + ex.getName() + "' has the wrong format.");
    }

    @ExceptionHandler(IdempotencyKeyException.class)
    ResponseEntity<ProblemDetail> handleIdempotencyKey(IdempotencyKeyException ex) {
        return Problems.of(ex.code(), ex.getMessage(), Map.of(IdempotencyKeyHeader.NAME, ex.error()));
    }

    // The database cannot be reached: a temporary fault, so 503 lets clients retry
    @ExceptionHandler({ DataAccessResourceFailureException.class, TransientDataAccessException.class })
    ResponseEntity<Object> handleDatabaseUnavailable(DataAccessException ex) {
        log.warn("Database unavailable", ex);
        return body(ErrorCode.INTERNAL, HttpStatus.SERVICE_UNAVAILABLE, "The service is temporarily unavailable. Please try again later.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return body(ErrorCode.INTERNAL, ErrorCode.INTERNAL.status(), "Something went wrong on our side. Please try again later.");
    }

    private static ResponseEntity<Object> body(ErrorCode code, HttpStatusCode status, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code.name());
        return ResponseEntity.status(status).body(problem);
    }
}
