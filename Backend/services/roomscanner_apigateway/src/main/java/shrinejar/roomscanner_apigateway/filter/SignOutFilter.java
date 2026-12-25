package shrinejar.roomscanner_apigateway.filter;

import java.time.Duration;
import java.time.Instant;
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

/** For the sign-out route: puts the access token on the deny list, then forwards to Account. */
@Component
public class SignOutFilter implements HandlerFilterFunction<ServerResponse, ServerResponse> {

    private static final Logger log = LoggerFactory.getLogger(SignOutFilter.class);

    private final AccessTokenReader accessTokenReader;
    private final RevokedTokenRepository revokedTokenRepository;

    SignOutFilter(AccessTokenReader accessTokenReader, RevokedTokenRepository revokedTokenRepository) {
        this.accessTokenReader = accessTokenReader;
        this.revokedTokenRepository = revokedTokenRepository;
    }

    @Override
    public ServerResponse filter(ServerRequest request, HandlerFunction<ServerResponse> next) throws Exception {
        Optional<AccessToken> token =
                accessTokenReader.readBearerToken(request.headers().firstHeader(HttpHeaders.AUTHORIZATION));

        // A missing, bad or expired token cannot be used anyway, so only a good one is listed
        if (token.isPresent()) {
            try {
                revokeToken(token.get());
            } catch (DataAccessException e) {
                log.warn("Redis is unavailable, could not revoke a token of account {}", token.get().accountId());
                return buildUnavailableReply();   // not forwarded: nothing has changed, so the user can retry
            }
        }
        return next.handle(request);
    }

    private void revokeToken(AccessToken token) {
        // Listed until it would expire anyway. The extra second keeps the lifetime above zero
        Duration lifetime = Duration.between(Instant.now(), token.expiresAt()).plusSeconds(1);
        revokedTokenRepository.saveRevokedToken(token.id(), token.accountId(), lifetime);
    }

    private static ServerResponse buildUnavailableReply() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Sign-out is temporarily unavailable. Try again shortly.");
        return ServerResponse.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
