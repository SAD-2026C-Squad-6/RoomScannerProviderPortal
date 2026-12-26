package shrinejar.roomscanner_accountservice.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import shrinejar.roomscanner_accountservice.account.lib.CloudinaryClient;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.account.model.PmsSubscriptionModel;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.LoginAccount;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

/** Account creation and shard routing with the repositories and the routing cache faked; the SQL itself is not covered here. */
class AccountServiceTest {

    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final AccountRoute ROUTE = new AccountRoute(ACCOUNT_ID, (short) 1);
    private static final AccountDirectoryEntryModel LAN_ROW =
        new AccountDirectoryEntryModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", (short) 1, null);
    private static final AccountDirectoryEntryModel MAI_ROW =
        new AccountDirectoryEntryModel(ACCOUNT_ID, "mai@gmail.com", "+61", "412345678", (short) 2, "google-sub-1");

    private final AccountDirectoryRepository directory = mock(AccountDirectoryRepository.class);
    private final AccountRepository shards = mock(AccountRepository.class);
    private final AccountRouteCache routes = mock(AccountRouteCache.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);   // lowest cost, to keep tests fast
    private final AccountService service = new AccountService(directory, shards, routes, mock(CloudinaryClient.class), encoder, Map.of());

    @BeforeEach
    void directoryAcceptsTheClaim() {
        when(directory.insert(any())).thenReturn(new AccountIdentifierUsage(false, false, false));
    }

    @Test
    void storesAccountInItsCountryShardWithHashedPassword() {
        UUID accountId = service.createAccount(request("Sample#Pass1"));

        AccountDirectoryEntryModel entry = claimedEntry();
        ArgumentCaptor<AccountModel> stored = ArgumentCaptor.forClass(AccountModel.class);
        verify(shards).insert(eq((short) 1), stored.capture());

        assertThat(entry.shardId()).isEqualTo((short) 1);
        assertThat(stored.getValue().id()).isEqualTo(entry.id()).isEqualTo(accountId);
        assertThat(stored.getValue().email()).isEqualTo("provider@example.com");
        assertThat(stored.getValue().passwordHash()).isNotEqualTo("Sample#Pass1");
        assertThat(encoder.matches("Sample#Pass1", stored.getValue().passwordHash())).isTrue();
    }

    @Test
    void aNewAccountStartsAtVersion1WithoutTypeAndLogo() {
        service.createAccount(request("Sample#Pass1"));

        ArgumentCaptor<AccountModel> stored = ArgumentCaptor.forClass(AccountModel.class);
        verify(shards).insert(anyShort(), stored.capture());
        assertThat(stored.getValue().providerType()).isNull();
        assertThat(stored.getValue().logoStorageKey()).isNull();
        assertThat(stored.getValue().version()).isEqualTo(1);
    }

    @Test
    void accountWithoutPasswordStoresNoHash() {
        service.createAccount(request(null));

        ArgumentCaptor<AccountModel> stored = ArgumentCaptor.forClass(AccountModel.class);
        verify(shards).insert(anyShort(), stored.capture());
        assertThat(stored.getValue().passwordHash()).isNull();
        assertThat(claimedEntry().googleSubject()).isEqualTo("google-sub-1");
    }

    @Test
    void aGoogleAccountIsReadFromTheDirectoryAndItsShardNeverFromTheCache() {
        when(directory.findByGoogleSubject("google-sub-1")).thenReturn(Optional.of(MAI_ROW));
        when(shards.findById((short) 2, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(null, AuthProvider.GOOGLE, true)));

        assertThat(service.findLoginAccountByGoogleSubject("google-sub-1"))
            .contains(new LoginAccount(ACCOUNT_ID, "lan@gmail.com", null, AuthProvider.GOOGLE, true));

        // The cache is only written, never read, so a stale route cannot be trusted
        verify(routes).save(MAI_ROW);
        verifyNoMoreInteractions(routes);
    }

    @Test
    void theRouteIsCachedOnlyAfterTheAccountIsFoundInItsShard() {
        when(directory.findByGoogleSubject("google-sub-1")).thenReturn(Optional.of(MAI_ROW));
        when(shards.findById((short) 2, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(null, AuthProvider.GOOGLE, true)));

        service.findLoginAccountByGoogleSubject("google-sub-1");

        InOrder order = inOrder(directory, shards, routes);
        order.verify(directory).findByGoogleSubject("google-sub-1");
        order.verify(shards).findById((short) 2, ACCOUNT_ID);
        order.verify(routes).save(MAI_ROW);
    }

    @Test
    void aDirectoryRowWithoutAnAccountIsNotFoundAndItsRouteIsNotCached() {
        when(directory.findByGoogleSubject("google-sub-1")).thenReturn(Optional.of(MAI_ROW));

        assertThat(service.findLoginAccountByGoogleSubject("google-sub-1")).isEmpty();

        verify(shards).findById((short) 2, ACCOUNT_ID);
        verifyNoInteractions(routes);
    }

    @Test
    void anUnknownGoogleSubjectFindsNothing() {
        assertThat(service.findLoginAccountByGoogleSubject("unknown-sub")).isEmpty();

        verifyNoInteractions(routes, shards);
    }

    @Test
    void takenIdentifierStopsBeforeTheShard() {
        when(directory.insert(any())).thenReturn(new AccountIdentifierUsage(true, true, false));

        assertThat(conflictFrom(() -> service.createAccount(request("Sample#Pass1")))).extracting(FieldError::field).containsExactly("email", "phoneNumber");

        verifyNoInteractions(shards);
        verify(directory, never()).delete(any());
    }

    @Test
    void failedShardInsertReleasesTheClaim() {
        RuntimeException failure = new IllegalStateException("shard down");
        doThrow(failure).when(shards).insert(anyShort(), any());

        assertThatThrownBy(() -> service.createAccount(request("Sample#Pass1"))).isSameAs(failure);

        AccountDirectoryEntryModel entry = claimedEntry();
        verify(directory).delete(entry.id());
    }

    @Test
    void failedCleanupStillReportsTheOriginalError() {
        RuntimeException failure = new IllegalStateException("shard down");
        doThrow(failure).when(shards).insert(anyShort(), any());
        doThrow(new IllegalStateException("directory down")).when(directory).delete(any());

        assertThatThrownBy(() -> service.createAccount(request("Sample#Pass1"))).isSameAs(failure);
    }

    @Test
    void availabilityNamesOnlyTheTakenIdentifiers() {
        when(directory.checkIdentifierUsage("provider@example.com", "+84", "912345678", null))
            .thenReturn(new AccountIdentifierUsage(false, true, false));

        assertThat(conflictFrom(() -> service.checkAccountIdentifierAvailability("provider@example.com", "+84", "912345678", null)))
            .extracting(FieldError::field, FieldError::code)
            .containsExactly(tuple("phoneNumber", "OCCUPIED"));
    }

    @Test
    void registeredGoogleAccountAdvisesGoogleSignIn() {
        when(directory.checkIdentifierUsage("provider@example.com", null, null, "google-sub-1"))
            .thenReturn(new AccountIdentifierUsage(true, false, true));

        assertThat(conflictFrom(() -> service.checkAccountIdentifierAvailability("provider@example.com", null, null, "google-sub-1")))
            .extracting(FieldError::field, FieldError::message)
            .containsExactly(tuple("email", "You already have an account. Sign in with Google instead"));
    }

    // The fields listed in the 409 that the action throws
    private static List<FieldError> conflictFrom(ThrowingCallable action) {
        FieldErrorsException conflict = catchThrowableOfType(FieldErrorsException.class, action);
        assertThat(conflict.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        return conflict.getErrors();
    }

    // ---------- shard routing ----------

    @Test
    void aCachedRouteByEmailNeverReachesTheDirectory() {
        when(routes.findByEmail("lan@gmail.com")).thenReturn(Optional.of(ROUTE));

        assertThat(service.findRouteByEmail("lan@gmail.com")).contains(ROUTE);
        verifyNoInteractions(directory);
    }

    @Test
    void aCachedRouteByPhoneNeverReachesTheDirectory() {
        when(routes.findByPhone("+84", "912345678")).thenReturn(Optional.of(ROUTE));

        assertThat(service.findRouteByPhone("+84", "912345678")).contains(ROUTE);
        verifyNoInteractions(directory);
    }

    @Test
    void aCachedRouteByIdNeverReachesTheDirectory() {
        when(routes.findById(ACCOUNT_ID)).thenReturn(Optional.of(ROUTE));

        assertThat(service.findRouteById(ACCOUNT_ID)).contains(ROUTE);
        verifyNoInteractions(directory);
    }

    @Test
    void aMissByEmailAsksTheDirectoryAndCachesTheRow() {
        when(directory.findByEmail("lan@gmail.com")).thenReturn(Optional.of(LAN_ROW));

        assertThat(service.findRouteByEmail("lan@gmail.com")).contains(ROUTE);
        verify(routes).save(LAN_ROW);
    }

    @Test
    void aMissByPhoneAsksTheDirectoryAndCachesTheRow() {
        when(directory.findByPhone("+84", "912345678")).thenReturn(Optional.of(LAN_ROW));

        assertThat(service.findRouteByPhone("+84", "912345678")).contains(ROUTE);
        verify(routes).save(LAN_ROW);
    }

    @Test
    void aMissByIdAsksTheDirectoryAndCachesTheRow() {
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(LAN_ROW));

        assertThat(service.findRouteById(ACCOUNT_ID)).contains(ROUTE);
        verify(routes).save(LAN_ROW);
    }

    @Test
    void anUnknownAccountFindsNothingAndCachesNothing() {
        assertThat(service.findRouteByEmail("nobody@gmail.com")).isEmpty();
        assertThat(service.findRouteByPhone("+84", "900000000")).isEmpty();
        assertThat(service.findRouteById(UUID.randomUUID())).isEmpty();

        verify(routes, never()).save(any());
    }

    // ---------- login account ----------

    @Test
    void aRedisFailureWhileCachingDoesNotFailARouteLookup() {
        doThrow(new RedisConnectionFailureException("Unable to connect to Redis")).when(routes).save(any());
        when(directory.findByEmail("lan@gmail.com")).thenReturn(Optional.of(LAN_ROW));

        assertThat(service.findRouteByEmail("lan@gmail.com")).contains(ROUTE);
    }

    @Test
    void aRedisFailureWhileCachingDoesNotFailTheGoogleSubjectLookup() {
        doThrow(new RedisConnectionFailureException("Unable to connect to Redis")).when(routes).save(any());
        when(directory.findByGoogleSubject("google-sub-1")).thenReturn(Optional.of(MAI_ROW));
        when(shards.findById((short) 2, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(null, AuthProvider.GOOGLE, true)));

        assertThat(service.findLoginAccountByGoogleSubject("google-sub-1")).isPresent();
    }

    @Test
    void aFailedCacheWriteIsLoggedWithoutPersonalData() {
        Logger serviceLog = (Logger) LoggerFactory.getLogger(AccountService.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        serviceLog.addAppender(logs);
        try {
            doThrow(new RedisConnectionFailureException("Unable to connect to Redis")).when(routes).save(any());
            when(directory.findByEmail("lan@gmail.com")).thenReturn(Optional.of(LAN_ROW));

            service.findRouteByEmail("lan@gmail.com");
        } finally {
            serviceLog.detachAppender(logs);
        }

        assertThat(logs.list).hasSize(1);
        assertThat(logs.list.get(0).getLevel()).isEqualTo(Level.WARN);
        assertThat(logs.list.get(0).getFormattedMessage()).contains("Redis", ACCOUNT_ID.toString()).doesNotContain("lan@gmail.com", "912345678");
    }

    private static final AccountRoute ROUTE_IN_SHARD_2 = new AccountRoute(ACCOUNT_ID, (short) 2);

    private static AccountModel storedAccount(String passwordHash, AuthProvider provider, boolean emailVerified) {
        return new AccountModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", "VN", "Acme Stay", "1 Test Street",
            passwordHash, provider, Role.USER, emailVerified, null, null, PmsSubscriptionModel.NONE, 1);
    }

    @Test
    void loginAccountByEmailIsReadFromTheShardTheRoutePointsTo() {
        when(routes.findByEmail("lan@gmail.com")).thenReturn(Optional.of(ROUTE_IN_SHARD_2));
        when(shards.findById((short) 2, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount("hash-1", AuthProvider.LOCAL, true)));

        assertThat(service.findLoginAccountByEmail("lan@gmail.com"))
            .contains(new LoginAccount(ACCOUNT_ID, "lan@gmail.com", "hash-1", AuthProvider.LOCAL, true));
        verifyNoInteractions(directory);
    }

    @Test
    void loginAccountByPhoneIsReadFromTheShardTheRoutePointsTo() {
        when(routes.findByPhone("+84", "912345678")).thenReturn(Optional.of(ROUTE_IN_SHARD_2));
        when(shards.findById((short) 2, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount("hash-1", AuthProvider.LOCAL, false)));

        assertThat(service.findLoginAccountByPhone("+84", "912345678"))
            .contains(new LoginAccount(ACCOUNT_ID, "lan@gmail.com", "hash-1", AuthProvider.LOCAL, false));
        verifyNoInteractions(directory);
    }

    @Test
    void aGoogleAccountHasNoPasswordHash() {
        when(routes.findByEmail("lan@gmail.com")).thenReturn(Optional.of(ROUTE_IN_SHARD_2));
        when(shards.findById((short) 2, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(null, AuthProvider.GOOGLE, true)));

        assertThat(service.findLoginAccountByEmail("lan@gmail.com"))
            .contains(new LoginAccount(ACCOUNT_ID, "lan@gmail.com", null, AuthProvider.GOOGLE, true));
    }

    @Test
    void anUnknownEmailOrPhoneNeverReachesAShard() {
        assertThat(service.findLoginAccountByEmail("nobody@gmail.com")).isEmpty();
        assertThat(service.findLoginAccountByPhone("+84", "900000000")).isEmpty();

        verifyNoInteractions(shards);
    }

    @Test
    void anAccountMissingFromItsShardIsNotFound() {
        when(routes.findByEmail("lan@gmail.com")).thenReturn(Optional.of(ROUTE_IN_SHARD_2));

        assertThat(service.findLoginAccountByEmail("lan@gmail.com")).isEmpty();
        verify(shards).findById((short) 2, ACCOUNT_ID);
    }

    @Test
    void loginAccountByIdIsReadFromTheShardTheRoutePointsTo() {
        when(routes.findById(ACCOUNT_ID)).thenReturn(Optional.of(ROUTE_IN_SHARD_2));
        when(shards.findById((short) 2, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount("hash-1", AuthProvider.LOCAL, true)));

        assertThat(service.findLoginAccountById(ACCOUNT_ID))
            .contains(new LoginAccount(ACCOUNT_ID, "lan@gmail.com", "hash-1", AuthProvider.LOCAL, true));
        verifyNoInteractions(directory);
    }

    @Test
    void activatingAnAccountUpdatesOnlyItsShard() {
        when(routes.findById(ACCOUNT_ID)).thenReturn(Optional.of(ROUTE_IN_SHARD_2));
        when(shards.updateEmailVerified((short) 2, ACCOUNT_ID)).thenReturn(true);

        assertThat(service.activateAccount(ACCOUNT_ID)).isTrue();
        verify(shards).updateEmailVerified((short) 2, ACCOUNT_ID);
        verifyNoMoreInteractions(shards);
    }

    @Test
    void anUnknownIdNeverReachesAShard() {
        assertThat(service.findLoginAccountById(UUID.randomUUID())).isEmpty();
        assertThat(service.activateAccount(UUID.randomUUID())).isFalse();

        verifyNoInteractions(shards);
    }

    @Test
    void anIdWhoseAccountIsGoneFromItsShardIsNotFound() {
        when(routes.findById(ACCOUNT_ID)).thenReturn(Optional.of(ROUTE_IN_SHARD_2));

        assertThat(service.findLoginAccountById(ACCOUNT_ID)).isEmpty();
        verify(shards).findById((short) 2, ACCOUNT_ID);
    }

    // The cached route still says shard 1, but the account has moved to shard 2
    private void accountHasMovedToShard2() {
        when(routes.findByEmail("mai@gmail.com")).thenReturn(Optional.of(ROUTE));
        when(routes.findByPhone("+61", "412345678")).thenReturn(Optional.of(ROUTE));
        when(routes.findById(ACCOUNT_ID)).thenReturn(Optional.of(ROUTE));
        when(directory.findByEmail("mai@gmail.com")).thenReturn(Optional.of(MAI_ROW));
        when(directory.findByPhone("+61", "412345678")).thenReturn(Optional.of(MAI_ROW));
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(MAI_ROW));
        when(shards.findById((short) 2, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount("hash-1", AuthProvider.LOCAL, true)));
        when(shards.updateEmailVerified((short) 2, ACCOUNT_ID)).thenReturn(true);
    }

    @Test
    void anOldCachedRouteIsCorrectedForEveryLookup() {
        accountHasMovedToShard2();

        assertThat(service.findLoginAccountByEmail("mai@gmail.com")).isPresent();
        assertThat(service.findLoginAccountByPhone("+61", "412345678")).isPresent();
        assertThat(service.findLoginAccountById(ACCOUNT_ID)).isPresent();
        assertThat(service.activateAccount(ACCOUNT_ID)).isTrue();

        // Each time the new route replaces the old one in the cache
        verify(routes, times(4)).save(MAI_ROW);
    }

    @Test
    void anOldPhoneNumberInTheCacheDoesNotFindTheMovedAccount() {
        accountHasMovedToShard2();
        when(routes.findByPhone("+84", "912345678")).thenReturn(Optional.of(ROUTE));

        assertThat(service.findLoginAccountByPhone("+84", "912345678")).isEmpty();
    }

    private static NewAccountRequest request(String password) {
        return new NewAccountRequest("provider@example.com", "+84", "912345678", "VN", "Acme Stay", "1 Test Street",
            password, password == null ? AuthProvider.GOOGLE : AuthProvider.LOCAL, Role.USER, password == null,
            password == null ? "google-sub-1" : null);
    }

    private AccountDirectoryEntryModel claimedEntry() {
        ArgumentCaptor<AccountDirectoryEntryModel> entry = ArgumentCaptor.forClass(AccountDirectoryEntryModel.class);
        verify(directory).insert(entry.capture());
        return entry.getValue();
    }
}
