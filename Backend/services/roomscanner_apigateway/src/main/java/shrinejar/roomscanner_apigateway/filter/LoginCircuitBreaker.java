package shrinejar.roomscanner_apigateway.filter;

import static org.springframework.cloud.gateway.server.mvc.filter.CircuitBreakerFilterFunctions.circuitBreaker;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.ServerResponse;

/** For the sign-in routes: stops calling Account while it keeps failing. */
public class LoginCircuitBreaker {

    public static HandlerFilterFunction<ServerResponse, ServerResponse> buildLoginBreaker() {
        HandlerFilterFunction<ServerResponse, ServerResponse> breaker = circuitBreaker(config -> config
                .setId("login")                                   // its settings are under instances.login
                .setStatusCodes("500", "502", "503", "504"));     // replies that count as failures, 401 does not

        return (request, next) -> {
            try {
                return breaker.filter(request, next);
            } catch (ResponseStatusException e) {                 // failed, timed out, or the circuit is open
                return buildUnavailableReply();
            }
        };
    }

    private static ServerResponse buildUnavailableReply() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Sign-in is temporarily unavailable. Try again shortly.");
        return ServerResponse.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
