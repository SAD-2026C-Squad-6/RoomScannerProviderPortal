package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** The cache with Redis faked. */
class LoginAttemptCacheTest {

    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final Duration LIFETIME = Duration.ofSeconds(42);

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final LoginAttemptCache cache = new LoginAttemptCache(redis);

    @BeforeEach
    void redisHasValueOperations() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void addingAnAttemptReturnsTheNewNumberAndRestartsTheTime() {
        when(values.increment("login-fail:" + ACCOUNT_ID)).thenReturn(3L);

        assertThat(cache.addAttempt(ACCOUNT_ID, LIFETIME)).isEqualTo(3);
        verify(redis).expire("login-fail:" + ACCOUNT_ID, LIFETIME);
    }

    @Test
    void deletingAttemptsRemovesTheCounter() {
        cache.deleteAttempts(ACCOUNT_ID);

        verify(redis).delete("login-fail:" + ACCOUNT_ID);
    }

    @Test
    void anAccountIsLockedWhileItsLockIsInRedis() {
        cache.saveLock(ACCOUNT_ID, LIFETIME);
        verify(values).set("login-lock:" + ACCOUNT_ID, "locked", LIFETIME);

        assertThat(cache.isLocked(ACCOUNT_ID)).isFalse();
        when(redis.hasKey("login-lock:" + ACCOUNT_ID)).thenReturn(true);
        assertThat(cache.isLocked(ACCOUNT_ID)).isTrue();
    }
}
