package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.ExpirationOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.types.Expiration;

/** The cache with Redis faked. */
class ActivationResendCacheTest {

    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final ActivationResendCache cache = new ActivationResendCache(redis);

    @BeforeEach
    void redisHasValueOperations() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void theWaitStartsOnlyWhenNoneIsRunning() {
        when(values.setIfAbsent("activation-wait:" + ACCOUNT_ID, "waiting", Duration.ofSeconds(60))).thenReturn(true, false);

        assertThat(cache.claimResendWait(ACCOUNT_ID, Duration.ofSeconds(60))).isTrue();
        assertThat(cache.claimResendWait(ACCOUNT_ID, Duration.ofSeconds(60))).isFalse();
    }

    // NX makes Redis keep an expiry that is already set, so later emails do not make the window longer
    @Test
    void addingAnEmailReturnsTheNewNumberAndSetsTheExpiryOnlyOnce() {
        when(values.increment("activation-resends:" + ACCOUNT_ID)).thenReturn(2L);

        assertThat(cache.addResend(ACCOUNT_ID, Duration.ofHours(24))).isEqualTo(2);
        verify(redis).expire("activation-resends:" + ACCOUNT_ID, Expiration.from(Duration.ofHours(24)), ExpirationOptions.builder().nx().build());
    }
}
