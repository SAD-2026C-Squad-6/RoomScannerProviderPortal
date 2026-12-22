package shrinejar.roomscanner_accountservice.auth;

import java.time.Duration;
import java.util.UUID;

import org.springframework.data.redis.connection.ExpirationOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.stereotype.Repository;

/** Redis store for asking for the activation email again: the wait between emails and how many were sent. Reads and writes only. */
@Repository
class ActivationResendCache {

    private static final String WAIT_PREFIX = "activation-wait:";
    private static final String COUNT_PREFIX = "activation-resends:";
    // Sets the expiry only when the key has none yet
    private static final ExpirationOptions ONLY_FIRST_TIME = ExpirationOptions.builder().nx().build();

    private final StringRedisTemplate redis;

    ActivationResendCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    // Starts the wait and returns true, or returns false while the account is still waiting.
    // It is one Redis command, so two requests at the same time cannot both start it
    boolean claimResendWait(UUID accountId, Duration wait) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(WAIT_PREFIX + accountId, "waiting", wait));
    }

    // Adds one email and returns the new number. Only the first email of a window sets the expiry,
    // so the count is forgotten one window after that email, however many follow
    long addResend(UUID accountId, Duration window) {
        String key = COUNT_PREFIX + accountId;
        long resends = redis.opsForValue().increment(key);
        redis.expire(key, Expiration.from(window), ONLY_FIRST_TIME);
        return resends;
    }
}
