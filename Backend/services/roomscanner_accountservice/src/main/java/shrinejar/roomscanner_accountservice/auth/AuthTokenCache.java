package shrinejar.roomscanner_accountservice.auth;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;
import tools.jackson.databind.json.JsonMapper;

/** Redis store for the auth flow: Google sign-ups in progress and refresh sessions. Reads and writes only. */
@Repository
class AuthTokenCache {

    private static final String SIGN_UP_PREFIX = "sso:registration:";
    private static final String REFRESH_PREFIX = "refresh:";
    private static final String ACTIVATION_PREFIX = "activate:";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final StringRedisTemplate redis;

    AuthTokenCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    // ---------- Google sign-ups ----------

    void saveSignUp(String token, GoogleIdentity identity, Duration lifetime) {
        redis.opsForValue().set(SIGN_UP_PREFIX + token, JSON.writeValueAsString(identity), lifetime);
    }

    Optional<GoogleIdentity> findSignUp(String token) {
        String json = redis.opsForValue().get(SIGN_UP_PREFIX + token);
        if (json == null) {
            return Optional.empty();
        }
        return Optional.of(JSON.readValue(json, GoogleIdentity.class));
    }

    void deleteSignUp(String token) {
        redis.delete(SIGN_UP_PREFIX + token);
    }

    // ---------- refresh sessions ----------

    void saveRefreshSession(String tokenHash, RefreshSession session, Duration lifetime) {
        redis.opsForValue().set(REFRESH_PREFIX + tokenHash, JSON.writeValueAsString(session), lifetime);
    }

    // Only reads: the session stays in Redis
    Optional<RefreshSession> findRefreshSession(String tokenHash) {
        String json = redis.opsForValue().get(REFRESH_PREFIX + tokenHash);
        if (json == null) {
            return Optional.empty();
        }
        return Optional.of(JSON.readValue(json, RefreshSession.class));
    }

    // Reads and deletes in one Redis command, so two requests cannot both get the session
    Optional<RefreshSession> takeRefreshSession(String tokenHash) {
        String json = redis.opsForValue().getAndDelete(REFRESH_PREFIX + tokenHash);
        if (json == null) {
            return Optional.empty();
        }
        return Optional.of(JSON.readValue(json, RefreshSession.class));
    }

    void deleteRefreshSession(String tokenHash) {
        redis.delete(REFRESH_PREFIX + tokenHash);
    }

    // ---------- activation links ----------

    void saveActivation(String tokenHash, UUID accountId, Duration lifetime) {
        redis.opsForValue().set(ACTIVATION_PREFIX + tokenHash, accountId.toString(), lifetime);
    }

    Optional<UUID> findActivation(String tokenHash) {
        String accountId = redis.opsForValue().get(ACTIVATION_PREFIX + tokenHash);
        if (accountId == null) {
            return Optional.empty();
        }
        return Optional.of(UUID.fromString(accountId));
    }
}
