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
class AuthTokenCacheTest {

    private static final GoogleIdentity LAN = new GoogleIdentity("sub-lan", "lan@gmail.com");
    private static final Duration LIFETIME = Duration.ofSeconds(42);

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final AuthTokenCache cache = new AuthTokenCache(redis);

    @BeforeEach
    void redisHasValueOperations() {
        when(redis.opsForValue()).thenReturn(values);
    }

    // ---------- Google sign-ups ----------

    @Test
    void savesASignUpUnderTheGivenTokenAndLifetimeAndReadsItBack() {
        cache.saveSignUp("ticket", LAN, LIFETIME);

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        verify(values).set(eq("sso:registration:ticket"), stored.capture(), eq(LIFETIME));
        when(values.get("sso:registration:ticket")).thenReturn(stored.getValue());

        assertThat(cache.findSignUp("ticket")).contains(LAN);
    }

    @Test
    void unknownSignUpFindsNothing() {
        assertThat(cache.findSignUp("never-issued")).isEmpty();
    }

    @Test
    void deleteRemovesTheSignUp() {
        cache.deleteSignUp("ticket");

        verify(redis).delete("sso:registration:ticket");
    }

    // ---------- refresh sessions ----------

    // Read-and-delete in one command is what makes a token work only once
    @ParameterizedTest
    @NullSource                        // password login
    @ValueSource(strings = "sub-lan")  // Google login
    void savesARefreshSessionAndTakesItBackInOneCommand(String googleSubject) {
        RefreshSession session = new RefreshSession(UUID.randomUUID(), googleSubject);
        cache.saveRefreshSession("abc123", session, LIFETIME);

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        verify(values).set(eq("refresh:abc123"), stored.capture(), eq(LIFETIME));
        when(values.getAndDelete("refresh:abc123")).thenReturn(stored.getValue());

        assertThat(cache.takeRefreshSession("abc123")).contains(session);
        verify(values, never()).get(any());
    }

    @Test
    void findingARefreshSessionLeavesItInRedis() {
        UUID accountId = UUID.randomUUID();
        when(values.get("refresh:abc123")).thenReturn("{\"accountId\":\"" + accountId + "\",\"googleSubject\":\"sub-lan\"}");

        assertThat(cache.findRefreshSession("abc123")).contains(new RefreshSession(accountId, "sub-lan"));
        verify(values, never()).getAndDelete(any());
    }

    // Sessions saved before the email was dropped are still in Redis for up to 7 days
    @Test
    void aRefreshSessionSavedWithAnEmailIsStillRead() {
        UUID accountId = UUID.randomUUID();
        when(values.getAndDelete("refresh:old-hash")).thenReturn(
            "{\"accountId\":\"" + accountId + "\",\"email\":\"lan@gmail.com\",\"googleSubject\":\"sub-lan\"}");

        assertThat(cache.takeRefreshSession("old-hash")).contains(new RefreshSession(accountId, "sub-lan"));
    }

    @Test
    void deletingARefreshSessionRemovesItsKey() {
        cache.deleteRefreshSession("abc123");

        verify(redis).delete("refresh:abc123");
    }

    @Test
    void unknownRefreshSessionFindsNothing() {
        assertThat(cache.findRefreshSession("never-stored")).isEmpty();
        assertThat(cache.takeRefreshSession("never-stored")).isEmpty();
    }

    // ---------- activation links ----------

    @Test
    void savesAnActivationAndFindsItsAccount() {
        UUID accountId = UUID.randomUUID();
        cache.saveActivation("abc123", accountId, LIFETIME);
        verify(values).set("activate:abc123", accountId.toString(), LIFETIME);

        when(values.get("activate:abc123")).thenReturn(accountId.toString());
        assertThat(cache.findActivation("abc123")).contains(accountId);
        assertThat(cache.findActivation("never-stored")).isEmpty();
    }
}
