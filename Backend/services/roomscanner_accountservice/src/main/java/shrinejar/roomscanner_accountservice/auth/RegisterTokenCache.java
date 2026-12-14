package shrinejar.roomscanner_accountservice.auth;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import tools.jackson.databind.json.JsonMapper;

/** Remembers in Redis who signed in with Google while they fill in the rest of the sign-up form. */
@Repository
class RegisterTokenCache {

    private static final String KEY_PREFIX = "sso:registration:";
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final StringRedisTemplate redis;

    RegisterTokenCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    // Stores the identity under a new random token and returns that token
    String save(GoogleIdentity identity) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        redis.opsForValue().set(KEY_PREFIX + token, JSON.writeValueAsString(identity), LIFETIME);
        return token;
    }

    // Empty when the token is unknown or has expired
    Optional<GoogleIdentity> find(String token) {
        return Optional.ofNullable(redis.opsForValue().get(KEY_PREFIX + token))
            .map(json -> JSON.readValue(json, GoogleIdentity.class));
    }

    void delete(String token) {
        redis.delete(KEY_PREFIX + token);
    }
}
