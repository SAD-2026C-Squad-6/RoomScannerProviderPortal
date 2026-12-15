package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;

/** The cache with Redis faked. */
class AccountServiceCacheTest {

    private static final GoogleIdentity LAN = new GoogleIdentity("sub-lan", "lan@gmail.com");

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final AccountServiceCache cache = new AccountServiceCache(redis);

    @BeforeEach
    void redisHasValueOperations() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void savesForTenMinutesUnderARandomTokenAndReadsItBack() {
        String token = cache.saveSignUp(LAN);

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        verify(values).set(eq("sso:registration:" + token), stored.capture(), eq(Duration.ofMinutes(10)));
        when(values.get("sso:registration:" + token)).thenReturn(stored.getValue());

        assertThat(cache.findSignUp(token)).contains(LAN);
    }

    @Test
    void everyTokenIsDifferentAndLongEnoughNotToBeGuessed() {
        assertThat(cache.saveSignUp(LAN)).hasSize(43).isNotEqualTo(cache.saveSignUp(LAN));
    }

    @Test
    void unknownTokenFindsNothing() {
        assertThat(cache.findSignUp("never-issued")).isEmpty();
    }

    @Test
    void deleteRemovesTheToken() {
        cache.deleteSignUp("ticket");

        verify(redis).delete("sso:registration:ticket");
    }

    // ---------- refresh tokens ----------

    @Test
    void refreshTokenIsStoredForSevenDaysOnlyAsAHash() {
        String token = cache.saveRefreshToken(new RefreshSession(UUID.randomUUID(), "lan@gmail.com", "sub-lan"));

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(values).set(key.capture(), value.capture(), eq(Duration.ofDays(7)));
        assertThat(token).hasSize(43);
        assertThat(key.getValue()).matches("refresh:[0-9a-f]{64}").doesNotContain(token);
        assertThat(value.getValue()).doesNotContain(token);
    }

    // Read-and-delete in one command is what makes a token work only once
    @ParameterizedTest
    @NullSource                        // password login
    @ValueSource(strings = "sub-lan")  // Google login
    void takingARefreshTokenReadsAndDeletesIt(String googleSubject) {
        RefreshSession session = new RefreshSession(UUID.randomUUID(), "lan@gmail.com", googleSubject);
        String token = cache.saveRefreshToken(session);
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(values).set(key.capture(), value.capture(), any(Duration.class));
        when(values.getAndDelete(key.getValue())).thenReturn(value.getValue());

        assertThat(cache.takeRefreshToken(token)).contains(session);
        verify(values, never()).get(any());
    }

    @Test
    void unknownRefreshTokenFindsNothing() {
        assertThat(cache.takeRefreshToken("never-issued")).isEmpty();
    }
}
