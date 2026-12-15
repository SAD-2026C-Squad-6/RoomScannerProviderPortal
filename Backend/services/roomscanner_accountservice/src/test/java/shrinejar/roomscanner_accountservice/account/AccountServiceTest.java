package shrinejar.roomscanner_accountservice.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

/** Account creation with both repositories faked; the SQL itself is not covered here. */
class AccountServiceTest {

    private final AccountDirectoryRepository directory = mock(AccountDirectoryRepository.class);
    private final AccountRepository shards = mock(AccountRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);   // lowest cost, to keep tests fast
    private final AccountService service = new AccountService(directory, shards, encoder);

    @BeforeEach
    void directoryAcceptsTheClaim() {
        when(directory.insert(any())).thenReturn(new AccountIdentifierUsage(false, false, false));
    }

    @Test
    void storesAccountInItsCountryShardWithHashedPassword() {
        assertThat(service.createAccount(request("Sample#Pass1"))).isEmpty();

        AccountDirectoryEntryModel entry = claimedEntry();
        ArgumentCaptor<AccountModel> stored = ArgumentCaptor.forClass(AccountModel.class);
        verify(shards).insert(eq((short) 1), stored.capture());

        assertThat(entry.shardId()).isEqualTo((short) 1);
        assertThat(stored.getValue().id()).isEqualTo(entry.id());
        assertThat(stored.getValue().email()).isEqualTo("provider@example.com");
        assertThat(stored.getValue().passwordHash()).isNotEqualTo("Sample#Pass1");
        assertThat(encoder.matches("Sample#Pass1", stored.getValue().passwordHash())).isTrue();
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
    void googleSubjectLookupAsksOnlyTheDirectory() {
        UUID accountId = UUID.randomUUID();
        when(directory.findAccountIdByGoogleSubject("google-sub-1")).thenReturn(Optional.of(accountId));

        assertThat(service.findAccountIdByGoogleSubject("google-sub-1")).contains(accountId);
        assertThat(service.findAccountIdByGoogleSubject("unknown-sub")).isEmpty();

        verifyNoInteractions(shards);
    }

    @Test
    void takenIdentifierStopsBeforeTheShard() {
        when(directory.insert(any())).thenReturn(new AccountIdentifierUsage(true, true, false));

        assertThat(service.createAccount(request("Sample#Pass1"))).extracting(FieldError::field).containsExactly("email", "phoneNumber");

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

        assertThat(service.checkAccountIdentifierAvailability("provider@example.com", "+84", "912345678", null))
            .extracting(FieldError::field, FieldError::code)
            .containsExactly(tuple("phoneNumber", "OCCUPIED"));
    }

    @Test
    void registeredGoogleAccountAdvisesGoogleSignIn() {
        when(directory.checkIdentifierUsage("provider@example.com", null, null, "google-sub-1"))
            .thenReturn(new AccountIdentifierUsage(true, false, true));

        assertThat(service.checkAccountIdentifierAvailability("provider@example.com", null, null, "google-sub-1"))
            .extracting(FieldError::field, FieldError::message)
            .containsExactly(tuple("email", "You already have an account. Sign in with Google instead"));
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
