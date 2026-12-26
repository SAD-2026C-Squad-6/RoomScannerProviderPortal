package shrinejar.roomscanner_accountservice.account;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import tools.jackson.databind.json.JsonMapper;

@Repository
class AccountRouteCache {

    private static final String EMAIL_PREFIX = "route:email:";
    private static final String PHONE_PREFIX = "route:phone:";
    private static final String ID_PREFIX = "route:id:";
    private static final String GOOGLE_PREFIX = "route:google:";
    static final Duration ROUTE_LIFETIME = Duration.ofHours(24);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final StringRedisTemplate redis;

    AccountRouteCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    Optional<AccountRoute> findByEmail(String email) {
        return read(EMAIL_PREFIX + email);
    }

    Optional<AccountRoute> findByPhone(String dialCode, String phoneNumber) {
        return read(buildPhoneKey(dialCode, phoneNumber));
    }

    Optional<AccountRoute> findById(UUID accountId) {
        return read(ID_PREFIX + accountId);
    }

    Optional<AccountRoute> findByGoogleSubject(String googleSubject) {
        return read(GOOGLE_PREFIX + googleSubject);
    }

    void save(AccountDirectoryEntryModel entry) {
        String route = JSON.writeValueAsString(new AccountRoute(entry.id(), entry.shardId()));

        redis.opsForValue().set(EMAIL_PREFIX + entry.email(), route, ROUTE_LIFETIME);
        redis.opsForValue().set(buildPhoneKey(entry.phoneDialCode(), entry.phoneNumber()), route, ROUTE_LIFETIME);
        redis.opsForValue().set(ID_PREFIX + entry.id(), route, ROUTE_LIFETIME);

        // Form accounts have no Google subject
        if (entry.googleSubject() != null) {
            redis.opsForValue().set(GOOGLE_PREFIX + entry.googleSubject(), route, ROUTE_LIFETIME);
        }
    }

    // Used when an account gives up its phone number
    void deletePhone(String dialCode, String phoneNumber) {
        redis.delete(buildPhoneKey(dialCode, phoneNumber));
    }

    // Used when an account moved to another shard
    void delete(AccountDirectoryEntryModel entry) {
        redis.delete(EMAIL_PREFIX + entry.email());
        redis.delete(buildPhoneKey(entry.phoneDialCode(), entry.phoneNumber()));
        redis.delete(ID_PREFIX + entry.id());

        // Form accounts have no Google subject
        if (entry.googleSubject() != null) {
            redis.delete(GOOGLE_PREFIX + entry.googleSubject());
        }
    }

    private Optional<AccountRoute> read(String key) {
        String json = redis.opsForValue().get(key);
        if (json == null) {
            return Optional.empty();
        }
        return Optional.of(JSON.readValue(json, AccountRoute.class));
    }

    private static String buildPhoneKey(String dialCode, String phoneNumber) {
        return PHONE_PREFIX + dialCode + ":" + phoneNumber;
    }
}
