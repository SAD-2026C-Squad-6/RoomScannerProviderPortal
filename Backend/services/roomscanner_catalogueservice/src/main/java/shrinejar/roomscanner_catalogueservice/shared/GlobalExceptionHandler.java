package shrinejar.roomscanner_catalogueservice.shared;

import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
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
import shrinejar.roomscanner_catalogueservice.shared.web.ApiError;
import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyException;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/** Turns framework and unexpected errors into the contract's error replies, see {@link ApiError}. */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // The request body is not valid JSON, has a field with the wrong type, or has a field this request does not take
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
        HttpMessageNotReadableException ex,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        String field = ex.getCause() instanceof JacksonException cause ? fieldOf(cause) : "";
        if (ex.getCause() instanceof UnrecognizedPropertyException) {
            return body(ErrorCode.INVALID_VALUE, "The request has a field that cannot be sent here.",
                Map.of(field, new FieldError("UNKNOWN", "This request does not take this field")));
        }
        if (field.isEmpty()) {
            return body(ErrorCode.MALFORMED_REQUEST, "The request body is not valid JSON.", Map.of());
        }
        return body(ErrorCode.MALFORMED_REQUEST, "The request body has a field with the wrong type.",
            Map.of(field, new FieldError("INVALID", "The value has the wrong type or format")));
    }

    // Where in the body the problem is, e.g. "sellable.baseQuantity"; empty when the JSON itself is broken
    private static String fieldOf(JacksonException cause) {
        return cause.getPath().stream().map(JacksonException.Reference::getPropertyName).filter(Objects::nonNull)
            .collect(Collectors.joining("."));
    }

    // Spring's own errors: unknown path, wrong method or content type
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
        Exception ex,
        Object body,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response == null) {
            return null;
        }
        String message = response.getBody() instanceof ProblemDetail problem && problem.getDetail() != null
            ? problem.getDetail() : "The request could not be handled.";
        return new ResponseEntity<>(ApiError.of(codeFor(status), message, Map.of()), response.getHeaders(), status);
    }

    private static ErrorCode codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> ErrorCode.NOT_FOUND;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            default -> status.is4xxClientError() ? ErrorCode.MALFORMED_REQUEST : ErrorCode.INTERNAL;
        };
    }

    // The provider id header is missing. The gateway sets X-Provider-Id after it checks the JWE.
    @Override
    protected ResponseEntity<Object> handleServletRequestBindingException(
        ServletRequestBindingException ex,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        if (ex instanceof MissingRequestHeaderException missing && ProviderIdHeader.NAME.equals(missing.getHeaderName())) {
            return body(ErrorCode.UNAUTHORIZED, "The request does not identify the provider. Sign in and try again.", Map.of());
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
        return body(ErrorCode.PAYLOAD_TOO_LARGE, "The image is larger than the size limit.", Map.of());
    }

    // A path or query value has the wrong format (e.g. a branch id that is not a UUID)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return body(ErrorCode.MALFORMED_REQUEST, "The value of '" + ex.getName() + "' has the wrong format.",
            Map.of(ex.getName(), new FieldError("INVALID", "The value has the wrong format")));
    }

    @ExceptionHandler(BadParameterException.class)
    ResponseEntity<Object> handleBadParameter(BadParameterException ex) {
        return body(ErrorCode.MALFORMED_REQUEST, "The value of '" + ex.parameter() + "' cannot be used.",
            Map.of(ex.parameter(), new FieldError("INVALID", ex.getMessage())));
    }

    @ExceptionHandler(IdempotencyKeyException.class)
    ResponseEntity<Object> handleIdempotencyKey(IdempotencyKeyException ex) {
        return body(ex.code(), ex.getMessage(), Map.of(IdempotencyKeyHeader.NAME, ex.error()));
    }

    // The database cannot be reached: a temporary fault, so 503 lets clients retry
    @ExceptionHandler({ DataAccessResourceFailureException.class, TransientDataAccessException.class })
    ResponseEntity<Object> handleDatabaseUnavailable(DataAccessException ex) {
        log.warn("Database unavailable", ex);
        return body(ErrorCode.SERVICE_UNAVAILABLE, "The service is temporarily unavailable. Please try again later.", Map.of());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return body(ErrorCode.INTERNAL, "Something went wrong on our side. Please try again later.", Map.of());
    }

    private static ResponseEntity<Object> body(ErrorCode code, String message, Map<String, FieldError> errors) {
        return ResponseEntity.status(code.status()).body(ApiError.of(code, message, errors));
    }
}
