package shrinejar.roomscanner_apigateway.filter;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.HandlerFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

import shrinejar.roomscanner_apigateway.filter.token.AccessToken;
import shrinejar.roomscanner_apigateway.filter.token.AccessTokenReader;
import shrinejar.roomscanner_apigateway.filter.token.RevokedTokenRepository;

/** For protected routes: only a signed-in provider gets through, and the service is told who it is. */
@Component
public class TokenCheckFilter implements HandlerFilterFunction<ServerResponse, ServerResponse> {

    public static final String PROVIDER_ID_HEADER = "X-Provider-Id";

    private static final Logger log = LoggerFactory.getLogger(TokenCheckFilter.class);

    private final AccessTokenReader accessTokenReader;
    private final RevokedTokenRepository revokedTokenRepository;

    TokenCheckFilter(AccessTokenReader accessTokenReader, RevokedTokenRepository revokedTokenRepository) {
        this.accessTokenReader = accessTokenReader;
        this.revokedTokenRepository = revokedTokenRepository;
    }

    @Override
    public ServerResponse filter(ServerRequest request, HandlerFunction<ServerResponse> next) throws Exception {
        Optional<AccessToken> token =
                accessTokenReader.readBearerToken(request.headers().firstHeader(HttpHeaders.AUTHORIZATION));
        if (token.isEmpty()) {
            return buildSignInReply();
        }

        try {
            if (revokedTokenRepository.existsRevokedToken(token.get().id())) {
                return buildSignInReply();
            }
        } catch (DataAccessException e) {
            // Without the deny list a signed-out token cannot be told apart, so nothing gets through
            log.warn("Redis is unavailable, could not check a token of account {}", token.get().accountId());
            return buildReply(HttpStatus.SERVICE_UNAVAILABLE, "The service is temporarily unavailable. Try again shortly.");
        }

        return next.handle(identifyProvider(request, token.get().accountId()));
    }

    // Replaces whatever the client sent, and keeps the token itself inside the gateway
    private static ServerRequest identifyProvider(ServerRequest request, String accountId) {
        return ServerRequest.from(request)
                .headers(headers -> {
                    headers.remove(HttpHeaders.AUTHORIZATION);
                    headers.set(PROVIDER_ID_HEADER, accountId);
                })
                .build();
    }

    private static ServerResponse buildSignInReply() {
        return buildReply(HttpStatus.UNAUTHORIZED, "Please sign in again.");
    }

    private static ServerResponse buildReply(HttpStatus status, String detail) {
        return ServerResponse.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
