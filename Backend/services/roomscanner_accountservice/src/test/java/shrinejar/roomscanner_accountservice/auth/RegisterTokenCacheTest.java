package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;

/** The cache with Redis faked. */
class RegisterTokenCacheTest {

    private static final GoogleIdentity LAN = new GoogleIdentity("sub-lan", "lan@gmail.com");

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RegisterTokenCache cache = new RegisterTokenCache(redis);

    @BeforeEach
    void redisHasValueOperations() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void savesForTenMinutesUnderARandomTokenAndReadsItBack() {
        String token = cache.save(LAN);

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        verify(values).set(eq("sso:registration:" + token), stored.capture(), eq(Duration.ofMinutes(10)));
        when(values.get("sso:registration:" + token)).thenReturn(stored.getValue());

        assertThat(cache.find(token)).contains(LAN);
    }

    @Test
    void everyTokenIsDifferentAndLongEnoughNotToBeGuessed() {
        assertThat(cache.save(LAN)).hasSize(43).isNotEqualTo(cache.save(LAN));
    }

    @Test
    void unknownTokenFindsNothing() {
        assertThat(cache.find("never-issued")).isEmpty();
    }

    @Test
    void deleteRemovesTheToken() {
        cache.delete("ticket");

        verify(redis).delete("sso:registration:ticket");
    }
}
