package shrinejar.roomscanner_accountservice.auth;

import java.time.Duration;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** Redis store for password logins: recent attempts and locked accounts. Reads and writes only. */
@Repository
class LoginAttemptCache {

    private static final String ATTEMPT_PREFIX = "login-fail:";
    private static final String LOCK_PREFIX = "login-lock:";

    private final StringRedisTemplate redis;

    LoginAttemptCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    // Adds one attempt and returns the new number. Redis counts one by one, so two requests never get the same number
    long addAttempt(UUID accountId, Duration lifetime) {
        String key = ATTEMPT_PREFIX + accountId;
        long attempts = redis.opsForValue().increment(key);
        redis.expire(key, lifetime);
        return attempts;
    }

    void deleteAttempts(UUID accountId) {
        redis.delete(ATTEMPT_PREFIX + accountId);
    }

    void saveLock(UUID accountId, Duration lifetime) {
        redis.opsForValue().set(LOCK_PREFIX + accountId, "locked", lifetime);
    }

    boolean isLocked(UUID accountId) {
        return Boolean.TRUE.equals(redis.hasKey(LOCK_PREFIX + accountId));
    }
}
