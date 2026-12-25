package shrinejar.roomscanner_apigateway.globalfilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

/** Answers with a clean 503 when a service cannot be reached, on every route (BE-U07). */
@RestControllerAdvice
class UnavailableServiceHandler {

    private static final Logger log = LoggerFactory.getLogger(UnavailableServiceHandler.class);

    // HttpServerErrorException: no instance of the service is registered
    // ResourceAccessException: it could not be connected to, or did not answer in time
    // A 500 that a service sends itself is not an exception here: it is passed on as it is
    @ExceptionHandler({HttpServerErrorException.class, ResourceAccessException.class})
    ProblemDetail handleUnavailable(RestClientException e) {
        log.warn("A service is unavailable: {}", e.getMostSpecificCause().toString());
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The service is temporarily unavailable. Try again shortly.");
    }
}
