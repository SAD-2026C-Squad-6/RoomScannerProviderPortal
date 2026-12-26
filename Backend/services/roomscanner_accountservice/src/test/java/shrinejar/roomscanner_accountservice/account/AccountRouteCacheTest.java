package shrinejar.roomscanner_accountservice.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;

/** The routing cache with Redis faked. */
class AccountRouteCacheTest {

    private static final UUID ID = UUID.randomUUID();
    private static final AccountDirectoryEntryModel LAN =
        new AccountDirectoryEntryModel(ID, "lan@gmail.com", "+84", "912345678", (short) 1, null);

    private static final UUID MAI_ID = UUID.randomUUID();
    private static final AccountDirectoryEntryModel MAI =
        new AccountDirectoryEntryModel(MAI_ID, "mai@gmail.com", "+61", "412345678", (short) 2, "google-sub-1");

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final AccountRouteCache cache = new AccountRouteCache(redis);

    @BeforeEach
    void redisHasValueOperations() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void oneRowIsStoredUnderEmailPhoneAndIdForADay() {
        cache.save(LAN);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> routes = ArgumentCaptor.forClass(String.class);
        verify(values, times(3)).set(keys.capture(), routes.capture(), eq(Duration.ofHours(24)));

        assertThat(keys.getAllValues()).containsExactlyInAnyOrder(
            "route:email:lan@gmail.com", "route:phone:+84:912345678", "route:id:" + ID);
        // The same short value under every key, and nothing else about the account
        assertThat(routes.getAllValues()).containsOnly(routes.getValue());
        assertThat(routes.getValue()).contains(ID.toString()).doesNotContain("lan@gmail.com", "912345678");
    }

    @Test
    void aStoredRouteIsFoundByEachIdentifier() {
        cache.save(LAN);
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> routes = ArgumentCaptor.forClass(String.class);
        verify(values, times(3)).set(keys.capture(), routes.capture(), eq(Duration.ofHours(24)));
        for (int i = 0; i < 3; i++) {
            when(values.get(keys.getAllValues().get(i))).thenReturn(routes.getAllValues().get(i));
        }

        AccountRoute route = new AccountRoute(ID, (short) 1);
        assertThat(cache.findByEmail("lan@gmail.com")).contains(route);
        assertThat(cache.findByPhone("+84", "912345678")).contains(route);
        assertThat(cache.findById(ID)).contains(route);
    }

    @Test
    void anIdentifierThatIsNotCachedFindsNothing() {
        assertThat(cache.findByEmail("nobody@gmail.com")).isEmpty();
        assertThat(cache.findByPhone("+84", "900000000")).isEmpty();
        assertThat(cache.findById(UUID.randomUUID())).isEmpty();
        assertThat(cache.findByGoogleSubject("unknown-sub")).isEmpty();
    }

    @Test
    void aGoogleAccountIsAlsoStoredUnderItsSubject() {
        cache.save(MAI);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(values, times(4)).set(keys.capture(), anyString(), eq(Duration.ofHours(24)));

        assertThat(keys.getAllValues()).containsExactlyInAnyOrder(
            "route:email:mai@gmail.com", "route:phone:+61:412345678", "route:id:" + MAI_ID, "route:google:google-sub-1");
    }

    @Test
    void aStoredGoogleRouteIsFoundByItsSubject() {
        cache.save(MAI);
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> routes = ArgumentCaptor.forClass(String.class);
        verify(values, times(4)).set(keys.capture(), routes.capture(), eq(Duration.ofHours(24)));
        when(values.get("route:google:google-sub-1"))
            .thenReturn(routes.getAllValues().get(keys.getAllValues().indexOf("route:google:google-sub-1")));

        assertThat(cache.findByGoogleSubject("google-sub-1")).contains(new AccountRoute(MAI_ID, (short) 2));
    }

    @Test
    void deletingAPhoneRemovesOnlyItsOwnKey() {
        cache.deletePhone("+84", "912345678");

        verify(redis).delete("route:phone:+84:912345678");
    }

    @Test
    void deletingAnAccountRemovesAllItsRoutes() {
        UUID accountId = UUID.randomUUID();

        cache.delete(new AccountDirectoryEntryModel(accountId, "mai@gmail.com", "+61", "412345678", (short) 2, "google-sub-1"));

        verify(redis).delete("route:email:mai@gmail.com");
        verify(redis).delete("route:phone:+61:412345678");
        verify(redis).delete("route:id:" + accountId);
        verify(redis).delete("route:google:google-sub-1");
    }
}
