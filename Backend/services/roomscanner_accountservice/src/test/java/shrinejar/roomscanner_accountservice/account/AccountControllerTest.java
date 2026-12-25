package shrinejar.roomscanner_accountservice.account;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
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

    private final AccountDirectoryRepository directory = mock(AccountDirectoryRepository.class);
    private final AccountRepository shards = mock(AccountRepository.class);
    private final AccountRouteCache routes = mock(AccountRouteCache.class);

    private final MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new AccountController(new AccountService(directory, shards, routes, new BCryptPasswordEncoder(4))))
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

    private static AccountModel storedAccount(ProviderType providerType, long version) {
        return new AccountModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", "VN", "Acme Stay", "1 Test Street",
            "secret-hash", AuthProvider.LOCAL, Role.USER, true, providerType, null, version);
    }
}
