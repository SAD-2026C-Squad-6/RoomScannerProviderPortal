package shrinejar.roomscanner_accountservice.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.lib.CloudinaryClient;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.account.model.PmsSubscriptionModel;
import shrinejar.roomscanner_accountservice.shared.GlobalExceptionHandler;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.ProviderType;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

/** The endpoints with the real controller, service and exception handler; the databases and the routing cache are faked. */
class AccountControllerTest {

    private static final String URL = "/api/v1/account/me";
    private static final String PROVIDER_ID = "X-Provider-Id";
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final short SHARD = 1;
    private static final AccountDirectoryEntryModel VN_ROW =
        new AccountDirectoryEntryModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", SHARD, null);

    private final AccountDirectoryRepository directory = mock(AccountDirectoryRepository.class);
    private final AccountRepository shards = mock(AccountRepository.class);
    private final AccountRouteCache routes = mock(AccountRouteCache.class);
    private final CloudinaryClient cloudinary = mock(CloudinaryClient.class);
    private final PlatformTransactionManager vnTransactions = mock(PlatformTransactionManager.class);

    private final MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new AccountController(new AccountService(directory, shards, routes, cloudinary, new BCryptPasswordEncoder(4),
            Map.of(SHARD, vnTransactions))))
        .setControllerAdvice(new GlobalExceptionHandler())
        .build();

    @Test
    void profileShowsTheStoredAccountWithoutItsPasswordHash() throws Exception {
        when(routes.findById(ACCOUNT_ID)).thenReturn(Optional.of(new AccountRoute(ACCOUNT_ID, SHARD)));
        when(shards.findById(SHARD, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(ProviderType.HOTEL, 3)));

        mvc.perform(get(URL).header(PROVIDER_ID, ACCOUNT_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(ACCOUNT_ID.toString()))
            .andExpect(jsonPath("$.email").value("lan@gmail.com"))
            .andExpect(jsonPath("$.phoneDialCode").value("+84"))
            .andExpect(jsonPath("$.phoneNumber").value("912345678"))
            .andExpect(jsonPath("$.country").value("VN"))
            .andExpect(jsonPath("$.companyName").value("Acme Stay"))
            .andExpect(jsonPath("$.address").value("1 Test Street"))
            .andExpect(jsonPath("$.providerType").value("HOTEL"))
            .andExpect(jsonPath("$.authProvider").value("LOCAL"))
            .andExpect(jsonPath("$.version").value(3))
            .andExpect(content().string(not(containsString("secret-hash"))));
    }

    @Test
    void aNewAccountHasNullTypeAndLogo() throws Exception {
        // Not in the cache, so the directory tells the shard
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(
            new AccountDirectoryEntryModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", SHARD, null)));
        when(shards.findById(SHARD, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(null, 1)));

        // The fields are there with null, not left out
        mvc.perform(get(URL).header(PROVIDER_ID, ACCOUNT_ID))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("\"providerType\":null")))
            .andExpect(content().string(containsString("\"logoUrl\":null")));
    }

    @Test
    void anUnknownAccountIsNotFound() throws Exception {
        mvc.perform(get(URL).header(PROVIDER_ID, ACCOUNT_ID))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("This account no longer exists"));
    }

    @Test
    void aMissingOrMalformedProviderIdIsABadRequest() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isBadRequest());
        mvc.perform(get(URL).header(PROVIDER_ID, "not-a-uuid")).andExpect(status().isBadRequest());
        verifyNoInteractions(directory, shards, routes);
    }

    @Test
    void aShardOutageIsUnavailable() throws Exception {
        when(routes.findById(ACCOUNT_ID)).thenReturn(Optional.of(new AccountRoute(ACCOUNT_ID, SHARD)));
        when(shards.findById(SHARD, ACCOUNT_ID)).thenThrow(new DataAccessResourceFailureException("shard down"));

        mvc.perform(get(URL).header(PROVIDER_ID, ACCOUNT_ID)).andExpect(status().isServiceUnavailable());
    }

    // ---------- editing ----------

    @Test
    void oneChangedFieldIsSavedAndTheRestStays() throws Exception {
        accountIsStored();

        edit("{\"companyName\":\"  New Stay \",\"version\":3}").andExpect(status().isOk());

        AccountModel saved = savedAccount();
        assertThat(saved.companyName()).isEqualTo("New Stay");
        assertThat(saved).isEqualTo(new AccountModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", "VN", "New Stay", "1 Test Street",
            "secret-hash", AuthProvider.LOCAL, Role.USER, true, ProviderType.HOTEL, null, PmsSubscriptionModel.NONE, 3));
        // The phone number stays, so the directory and the cache are not touched
        verify(directory, never()).updatePhone(any(), any(), any(), any(), any());
        verifyNoInteractions(routes);
    }

    @Test
    void theAnswerIsTheSavedProfile() throws Exception {
        accountIsStored();
        edit("{\"providerType\":\"RESORT\",\"version\":3}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.providerType").value("RESORT"))
            .andExpect(jsonPath("$.version").value(4));
    }

    @Test
    void aNewPhoneIsClaimedAndTheOldOneForgottenBeforeTheShardIsSaved() throws Exception {
        accountIsStored();

        edit("{\"phoneNumber\":\"0987654321\",\"address\":\"2 New Street\",\"version\":3}").andExpect(status().isOk());

        InOrder order = inOrder(directory, routes, shards);
        order.verify(directory).updatePhone(ACCOUNT_ID, "+84", "912345678", "+84", "987654321");
        order.verify(routes).deletePhone("+84", "912345678");
        order.verify(shards).updateProfile(eq(SHARD), any());
        assertThat(savedAccount().phoneNumber()).isEqualTo("987654321");
        assertThat(savedAccount().address()).isEqualTo("2 New Street");
        verify(directory, never()).updatePhone(ACCOUNT_ID, "+84", "987654321", "+84", "912345678");
    }

    @Test
    void sendingTheSameValuesSavesNothing() throws Exception {
        accountIsStored();

        edit("{\"companyName\":\"Acme Stay\",\"phoneNumber\":\"0912345678\",\"version\":3}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.version").value(3));

        nothingIsSaved();
    }

    @Test
    void theEmailCannotBeChanged() throws Exception {
        accountIsStored();

        edit("{\"email\":\"new@gmail.com\",\"version\":3}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("lan@gmail.com"));

        nothingIsSaved();
    }

    @Test
    void invalidFieldsAreListedTogether() throws Exception {
        accountIsStored();

        edit("{\"phoneNumber\":\"12\",\"country\":\"XX\",\"companyName\":\" \",\"address\":\"" + "a".repeat(256) + "\",\"version\":3}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.phoneNumber.code").value("INVALID_VALUE"))
            .andExpect(jsonPath("$.errors.country.code").value("UNKNOWN_VALUE"))
            .andExpect(jsonPath("$.errors.companyName.code").value("REQUIRED"))
            .andExpect(jsonPath("$.errors.address.code").value("INVALID_LENGTH"));

        nothingIsSaved();
    }

    @Test
    void aNewDialCodeIsCheckedAgainstTheStoredNumber() throws Exception {
        accountIsStored();

        edit("{\"phoneDialCode\":\"+1\",\"version\":3}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.phoneNumber.code").value("INVALID_VALUE"));

        nothingIsSaved();
    }

    @Test
    void anUnknownProviderTypeIsABadRequest() throws Exception {
        accountIsStored();
        edit("{\"providerType\":\"CASTLE\",\"version\":3}").andExpect(status().isBadRequest());
        nothingIsSaved();
    }

    @Test
    void theVersionIsRequiredAndMustBeTheLatest() throws Exception {
        accountIsStored();

        edit("{\"companyName\":\"New Stay\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.version.code").value("REQUIRED"));
        edit("{\"companyName\":\"New Stay\",\"version\":2}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors.version.code").value("OUTDATED"));

        nothingIsSaved();
    }

    @Test
    void aPhoneOfAnotherAccountIsAConflict() throws Exception {
        accountIsStored();
        when(directory.updatePhone(any(), any(), any(), any(), any())).thenThrow(new DuplicateKeyException("taken"));

        edit("{\"phoneNumber\":\"987654321\",\"version\":3}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors.phoneNumber.code").value("OCCUPIED"));

        verifyNoInteractions(routes);
        verify(shards, never()).updateProfile(anyShort(), any());
    }

    @Test
    void anotherEditThatClaimedAPhoneFirstIsAConflict() throws Exception {
        accountIsStored();
        when(directory.updatePhone(any(), any(), any(), any(), any())).thenReturn(false);

        edit("{\"phoneNumber\":\"987654321\",\"version\":3}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors.version.code").value("OUTDATED"));

        verify(shards, never()).updateProfile(anyShort(), any());
    }

    @Test
    void theOldPhoneComesBackWhenTheShardWasEditedInBetween() throws Exception {
        accountIsStored();
        when(shards.updateProfile(anyShort(), any())).thenReturn(false);

        edit("{\"phoneNumber\":\"987654321\",\"version\":3}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors.version.code").value("OUTDATED"));

        verify(directory).updatePhone(ACCOUNT_ID, "+84", "987654321", "+84", "912345678");
    }

    @Test
    void theOldPhoneComesBackWhenTheShardIsDown() throws Exception {
        accountIsStored();
        when(shards.updateProfile(anyShort(), any())).thenThrow(new DataAccessResourceFailureException("shard down"));

        edit("{\"phoneNumber\":\"987654321\",\"version\":3}").andExpect(status().isServiceUnavailable());

        verify(directory).updatePhone(ACCOUNT_ID, "+84", "987654321", "+84", "912345678");
    }

    @Test
    void theOldPhoneComesBackWhenRedisIsDown() throws Exception {
        accountIsStored();
        doThrow(new RedisConnectionFailureException("redis down")).when(routes).deletePhone(any(), any());

        edit("{\"phoneNumber\":\"987654321\",\"version\":3}").andExpect(status().isServiceUnavailable());

        verify(directory).updatePhone(ACCOUNT_ID, "+84", "987654321", "+84", "912345678");
        verify(shards, never()).updateProfile(anyShort(), any());
    }

    @Test
    void editingAnUnknownAccountIsNotFound() throws Exception {
        edit("{\"companyName\":\"New Stay\",\"version\":3}").andExpect(status().isNotFound());
    }

    // ---------- moving to another shard ----------

    private static final short AU_SHARD = 2;
    private static final String MOVE_TO_AU =
        "{\"country\":\"au\",\"phoneDialCode\":\"+61\",\"phoneNumber\":\"0412345678\",\"version\":3}";

    @Test
    void aCountryInTheSameShardMovesNothing() throws Exception {
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(
            new AccountDirectoryEntryModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", (short) 0, null)));
        when(shards.findById((short) 0, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(ProviderType.HOTEL, 3)));
        when(shards.updateProfile(anyShort(), any())).thenReturn(true);

        edit("{\"country\":\"FR\",\"version\":3}").andExpect(status().isOk());

        verify(shards).updateProfile(eq((short) 0), any());
        verifyNoInteractions(vnTransactions);
    }

    @Test
    void anotherCountryMovesTheWholeAccountInTheRightOrder() throws Exception {
        accountCanMove();

        edit(MOVE_TO_AU)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.country").value("AU"))
            .andExpect(jsonPath("$.phoneNumber").value("412345678"))
            .andExpect(jsonPath("$.version").value(4));

        AccountModel moved = new AccountModel(ACCOUNT_ID, "lan@gmail.com", "+61", "412345678", "AU", "Acme Stay", "1 Test Street",
            "secret-hash", AuthProvider.LOCAL, Role.USER, true, ProviderType.HOTEL, null, PmsSubscriptionModel.NONE, 4);
        InOrder order = inOrder(shards, directory, vnTransactions, routes);
        order.verify(vnTransactions).getTransaction(any());
        order.verify(shards).delete(SHARD, ACCOUNT_ID, 3);
        order.verify(shards).deleteLeftover(AU_SHARD, ACCOUNT_ID);
        order.verify(shards).insert(AU_SHARD, moved);
        order.verify(directory).updateShard(VN_ROW, "+61", "412345678", AU_SHARD);
        order.verify(vnTransactions).commit(any());
        order.verify(routes).delete(VN_ROW);
        verify(vnTransactions, never()).rollback(any());
    }

    @Test
    void aMoveStopsWhenTheAccountWasEditedOrMovedInBetween() throws Exception {
        accountCanMove();
        when(shards.delete(anyShort(), any(), anyLong())).thenReturn(false);
        edit(MOVE_TO_AU).andExpect(status().isConflict()).andExpect(jsonPath("$.errors.version.code").value("OUTDATED"));

        when(shards.delete(anyShort(), any(), anyLong())).thenReturn(true);
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(VN_ROW), Optional.of(
            new AccountDirectoryEntryModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", AU_SHARD, null)));
        edit(MOVE_TO_AU).andExpect(status().isConflict()).andExpect(jsonPath("$.errors.version.code").value("OUTDATED"));

        // The account in the other shard may be the real one, so it is not touched
        verify(shards, never()).deleteLeftover(anyShort(), any());
        verify(shards, never()).insert(anyShort(), any());
        verify(vnTransactions, times(2)).rollback(any());
    }

    @Test
    void anEditThatArrivesJustAfterAMoveIsAConflict() throws Exception {
        accountIsStored();
        when(shards.findById(SHARD, ACCOUNT_ID)).thenReturn(Optional.empty());

        edit(MOVE_TO_AU).andExpect(status().isConflict()).andExpect(jsonPath("$.errors.version.code").value("OUTDATED"));
        nothingIsSaved();
    }

    @Test
    void aMoveWithATakenPhoneIsUndone() throws Exception {
        accountCanMove();
        when(directory.updateShard(any(), any(), any(), anyShort())).thenThrow(new DuplicateKeyException("taken"));

        edit(MOVE_TO_AU).andExpect(status().isConflict()).andExpect(jsonPath("$.errors.phoneNumber.code").value("OCCUPIED"));

        moveIsRolledBack();
        verify(shards, times(2)).deleteLeftover(AU_SHARD, ACCOUNT_ID);   // before the copy, and the copy itself
    }

    @Test
    void aMoveThatLostItsPhoneToAnotherEditIsUndone() throws Exception {
        accountCanMove();
        when(directory.updateShard(any(), any(), any(), anyShort())).thenReturn(false);

        edit(MOVE_TO_AU).andExpect(status().isConflict()).andExpect(jsonPath("$.errors.version.code").value("OUTDATED"));

        moveIsRolledBack();
        verify(shards, times(2)).deleteLeftover(AU_SHARD, ACCOUNT_ID);
    }

    @Test
    void theCopyIsKeptWhenItIsUnknownWhetherTheDirectoryWasUpdated() throws Exception {
        accountCanMove();
        when(directory.updateShard(any(), any(), any(), anyShort())).thenThrow(new QueryTimeoutException("no answer"));

        edit(MOVE_TO_AU).andExpect(status().isServiceUnavailable());

        moveIsRolledBack();
        verify(shards, times(1)).deleteLeftover(AU_SHARD, ACCOUNT_ID);   // only before the copy
    }

    @Test
    void aMoveFailsCleanlyWhenAShardIsDown() throws Exception {
        accountCanMove();
        doThrow(new DataAccessResourceFailureException("shard down")).when(shards).insert(anyShort(), any());
        edit(MOVE_TO_AU).andExpect(status().isServiceUnavailable());
        moveIsRolledBack();

        when(vnTransactions.getTransaction(any())).thenThrow(new CannotCreateTransactionException("shard down"));
        edit(MOVE_TO_AU).andExpect(status().isServiceUnavailable());
        verify(directory, never()).updateShard(any(), any(), any(), anyShort());
    }

    @Test
    void aFailureAfterTheMoveDoesNotFailTheEdit() throws Exception {
        accountCanMove();
        doThrow(new TransactionSystemException("connection lost")).when(vnTransactions).commit(any());
        doThrow(new RedisConnectionFailureException("redis down")).when(routes).delete(any());

        edit(MOVE_TO_AU).andExpect(status().isOk());
    }

    private void accountCanMove() {
        accountIsStored();
        when(shards.delete(anyShort(), any(), anyLong())).thenReturn(true);
        when(directory.updateShard(any(), any(), any(), anyShort())).thenReturn(true);
    }

    private void moveIsRolledBack() {
        verify(vnTransactions).rollback(any());
        verify(vnTransactions, never()).commit(any());
        verifyNoInteractions(routes);
    }

    // ---------- logo ----------

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 1, 2};
    private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};

    @Test
    void aFirstLogoIsUploadedAndSaved() throws Exception {
        logoCanBeSaved(null);

        uploadLogo(PNG)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.logoUrl").value("https://img.test/new"))
            .andExpect(jsonPath("$.companyName").value("Acme Stay"))
            .andExpect(jsonPath("$.version").value(4));

        verify(shards).updateLogo(SHARD, ACCOUNT_ID, 3, "new");
        verify(cloudinary, never()).deleteLogo(any());
    }

    @Test
    void theOldLogoIsDeletedOnlyAfterTheNewOneIsSaved() throws Exception {
        logoCanBeSaved("old");

        uploadLogo(JPEG).andExpect(status().isOk());

        InOrder order = inOrder(cloudinary, shards);
        order.verify(cloudinary).uploadLogo(JPEG);
        order.verify(shards).updateLogo(SHARD, ACCOUNT_ID, 3, "new");
        order.verify(cloudinary).deleteLogo("old");
    }

    @Test
    void anOldLogoThatCannotBeDeletedDoesNotFailTheUpload() throws Exception {
        logoCanBeSaved("old");
        doThrow(new ResourceAccessException("down")).when(cloudinary).deleteLogo(any());

        uploadLogo(PNG).andExpect(status().isOk());
    }

    @Test
    void onlyRealImagesAreUploaded() throws Exception {
        uploadLogo("GIF89a-something".getBytes()).andExpect(status().isUnsupportedMediaType());
        uploadLogo(new byte[] {1}).andExpect(status().isUnsupportedMediaType());
        uploadLogo(new byte[0]).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.file.code").value("REQUIRED"));

        verifyNoInteractions(cloudinary, directory, shards);
    }

    @Test
    void theCurrentLogoStaysWhenCloudinaryIsDown() throws Exception {
        logoCanBeSaved("old");
        when(cloudinary.uploadLogo(any())).thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));

        uploadLogo(PNG).andExpect(status().isServiceUnavailable());

        verify(shards, never()).updateLogo(anyShort(), any(), anyLong(), any());
        verify(cloudinary, never()).deleteLogo(any());
    }

    @Test
    void theNewImageIsDeletedWhenTheAccountWasEditedInBetween() throws Exception {
        logoCanBeSaved("old");
        when(shards.updateLogo(anyShort(), any(), anyLong(), any())).thenReturn(false);

        uploadLogo(PNG).andExpect(status().isConflict()).andExpect(jsonPath("$.errors.version.code").value("OUTDATED"));

        verify(cloudinary).deleteLogo("new");
        verify(cloudinary, never()).deleteLogo("old");
    }

    @Test
    void theProfileShowsTheLogoUrl() throws Exception {
        logoCanBeSaved("old");
        when(cloudinary.buildLogoUrl("old")).thenReturn("https://img.test/old");

        mvc.perform(get(URL).header(PROVIDER_ID, ACCOUNT_ID)).andExpect(jsonPath("$.logoUrl").value("https://img.test/old"));
    }

    private void logoCanBeSaved(String currentKey) {
        accountIsStored();
        when(shards.findById(SHARD, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(ProviderType.HOTEL, 3).withLogo(currentKey)));
        when(shards.updateLogo(anyShort(), any(), anyLong(), any())).thenReturn(true);
        when(cloudinary.uploadLogo(any())).thenReturn("new");
        when(cloudinary.buildLogoUrl("new")).thenReturn("https://img.test/new");
    }

    private ResultActions uploadLogo(byte[] image) throws Exception {
        return mvc.perform(multipart(HttpMethod.PUT, URL + "/logo")
            .file(new MockMultipartFile("file", "logo.png", "image/png", image)).header(PROVIDER_ID, ACCOUNT_ID));
    }

    // A Vietnamese account at version 3, and every save succeeds
    private void accountIsStored() {
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(
            new AccountDirectoryEntryModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", SHARD, null)));
        when(shards.findById(SHARD, ACCOUNT_ID)).thenReturn(Optional.of(storedAccount(ProviderType.HOTEL, 3)));
        when(directory.updatePhone(any(), any(), any(), any(), any())).thenReturn(true);
        when(shards.updateProfile(anyShort(), any())).thenReturn(true);
    }

    private ResultActions edit(String body) throws Exception {
        return mvc.perform(patch(URL).header(PROVIDER_ID, ACCOUNT_ID).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private AccountModel savedAccount() {
        ArgumentCaptor<AccountModel> saved = ArgumentCaptor.forClass(AccountModel.class);
        verify(shards).updateProfile(eq(SHARD), saved.capture());
        return saved.getValue();
    }

    private void nothingIsSaved() {
        verify(directory, never()).updatePhone(any(), any(), any(), any(), any());
        verify(shards, never()).updateProfile(anyShort(), any());
        verifyNoInteractions(routes);
    }

    private static AccountModel storedAccount(ProviderType providerType, long version) {
        return new AccountModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", "VN", "Acme Stay", "1 Test Street",
            "secret-hash", AuthProvider.LOCAL, Role.USER, true, providerType, null, PmsSubscriptionModel.NONE, version);
    }
}
