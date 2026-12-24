package shrinejar.roomscanner_apigateway.filter.token;

import java.time.Instant;

/** What the gateway needs from a genuine access token. */
public record AccessToken(String id, String accountId, Instant expiresAt) {}
