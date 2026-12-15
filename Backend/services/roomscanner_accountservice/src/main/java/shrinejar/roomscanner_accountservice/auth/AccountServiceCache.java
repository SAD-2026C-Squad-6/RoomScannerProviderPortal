package shrinejar.roomscanner_accountservice.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;
import tools.jackson.databind.json.JsonMapper;

/** Account service Redis: Google sign-ups in progress and refresh tokens. */
@Repository
class AccountServiceCache {

    private static final String SIGN_UP_PREFIX = "sso:registration:";
    private static final String REFRESH_PREFIX = "refresh:";
    private static final Duration SIGN_UP_LIFETIME = Duration.ofMinutes(10);
    static final Duration REFRESH_LIFETIME = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final StringRedisTemplate redis;

    AccountServiceCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    // ---------- Google sign-up ----------

    // Stores the identity under a new random token and returns that token
    String saveSignUp(GoogleIdentity identity) {
        String token = randomToken();
        redis.opsForValue().set(SIGN_UP_PREFIX + token, JSON.writeValueAsString(identity), SIGN_UP_LIFETIME);
        return token;
    }

    // Empty when the token is unknown or has expired
    Optional<GoogleIdentity> findSignUp(String token) {
        return Optional.ofNullable(redis.opsForValue().get(SIGN_UP_PREFIX + token))
            .map(json -> JSON.readValue(json, GoogleIdentity.class));
    }

    void deleteSignUp(String token) {
        redis.delete(SIGN_UP_PREFIX + token);
    }

    // ---------- Refresh tokens ----------

    // Stores the session for 7 days under a new refresh token and returns that token
    String saveRefreshToken(RefreshSession session) {
        String token = randomToken();
        redis.opsForValue().set(refreshKey(token), JSON.writeValueAsString(session), REFRESH_LIFETIME);
        return token;
    }

    // Reads and deletes in one step, so a token works only once, even if two requests arrive together
    Optional<RefreshSession> takeRefreshToken(String token) {
        String json = redis.opsForValue().getAndDelete(refreshKey(token));
        if (json == null) {
            return Optional.empty();
        }
        return Optional.of(JSON.readValue(json, RefreshSession.class));
    }

    // ---------- helpers ----------

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // Only a hash of the token goes into Redis, so a copy of Redis holds nothing usable
    private static String refreshKey(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return REFRESH_PREFIX + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
