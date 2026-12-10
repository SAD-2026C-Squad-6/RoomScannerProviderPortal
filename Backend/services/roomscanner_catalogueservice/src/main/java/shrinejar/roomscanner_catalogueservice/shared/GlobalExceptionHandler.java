package shrinejar.roomscanner_catalogueservice.shared;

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
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    // Exception handler: Request body could not be parsed
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
        HttpMessageNotReadableException ex, 
        HttpHeaders headers, 
        HttpStatusCode status, 
        WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST,
            "The request body is not valid JSON or has a field with the wrong type. See the API documentation for the expected format.");

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problem);
    }

    // Exception handler: the caller's provider id header is missing.
    // Until the gateway checks the JWE, the provider id arrives in the X-Provider-Id header.
    @Override
    protected ResponseEntity<Object> handleServletRequestBindingException(
        ServletRequestBindingException ex,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request) {
        if (ex instanceof MissingRequestHeaderException missing && ProviderIdHeader.NAME.equals(missing.getHeaderName())) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED,
                "The request does not identify the provider. Sign in and try again.");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
        }
        return super.handleServletRequestBindingException(ex, headers, status, request);
    }

    // Exception: a path variable or header has the wrong format (e.g. a branch id that is not a UUID)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST,
            "The value of '" + ex.getName() + "' has the wrong format.");

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problem);
    }

    // Exception: Database connection error
    @ExceptionHandler({ DataAccessResourceFailureException.class, TransientDataAccessException.class })
    ResponseEntity<ProblemDetail> handleDatabaseUnavailable(DataAccessException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.SERVICE_UNAVAILABLE,
            "The service is temporarily unavailable. Please try again later.");

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problem);
    }

    // Exeption: Other database unexpected error
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ProblemDetail> handleDatabaseError(DataAccessException ex) {
        return internalServerError();
    }

    // Catch all unhandled exceptions
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        return internalServerError();
    }

    private ResponseEntity<ProblemDetail> internalServerError() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "Something went wrong on our side. Please try again later.");

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problem);
    }
}