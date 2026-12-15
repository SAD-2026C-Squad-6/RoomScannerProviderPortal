package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import shrinejar.roomscanner_accountservice.account.AccountExternalApi;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;
import shrinejar.roomscanner_accountservice.auth.lib.AccessTokenIssuer;
import shrinejar.roomscanner_accountservice.auth.lib.GoogleClient;
import shrinejar.roomscanner_accountservice.shared.GlobalExceptionHandler;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;
import tools.jackson.databind.json.JsonMapper;

/** The endpoints with the real controller, service and exception handler; the account module, Google and Redis are faked. */
class AuthControllerTest {

    private static final String URL = "/api/v1/auth/form-register";

    private static final GoogleIdentity LAN = new GoogleIdentity("sub-lan", "lan@gmail.com");

    // A mock returns an empty list by default, which means "nothing is taken"
    private final AccountExternalApi accountApi = mock(AccountExternalApi.class);
    // These two return an empty Optional by default: Google rejects the token, the token is unknown
    private final GoogleClient googleClient = mock(GoogleClient.class);
    private final AccountServiceCache tokenCache = mock(AccountServiceCache.class);
    private final AccessTokenIssuer tokenIssuer = mock(AccessTokenIssuer.class);

    private final MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new AuthController(new AuthService(accountApi, googleClient, tokenCache, tokenIssuer)))
        .setControllerAdvice(new GlobalExceptionHandler())
        .build();

    @Test
    void validFormCreatesLocalAccount() throws Exception {
        register(validForm()).andExpect(status().isCreated()).andExpect(content().string(""));

        assertThat(createdAccount()).isEqualTo(new NewAccountRequest(
            "provider@example.com", "+84", "912345678", "VN", "Acme Stay", "1 Test Street",
            "Sample#Pass1", AuthProvider.LOCAL, Role.USER, false, null));
    }

    @Test
    void inputIsNormalizedBeforeItIsUsed() throws Exception {
        Map<String, String> form = validForm();
        form.put("email", "  Provider@Example.COM ");
        form.put("phoneDialCode", " +84 ");
        form.put("phoneNumber", " 0912345678 ");
        form.put("country", " vn ");
        form.put("companyName", "  Acme Stay ");
        form.put("password", " Sample#Pass1 ");
        form.put("repeatPassword", " Sample#Pass1 ");

        register(form).andExpect(status().isCreated());

        verify(accountApi).checkAccountIdentifierAvailability("provider@example.com", "+84", "912345678", null);
        NewAccountRequest account = createdAccount();
        assertThat(account.country()).isEqualTo("VN");
        assertThat(account.companyName()).isEqualTo("Acme Stay");
        assertThat(account.password()).isEqualTo(" Sample#Pass1 ");   // passwords are not trimmed
    }

    @Test
    void everyMissingFieldIsReported() throws Exception {
        register(Map.of())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(8)))
            .andExpect(jsonPath("$.errors.email.code").value("REQUIRED"))
            .andExpect(jsonPath("$.errors.repeatPassword.code").value("REQUIRED"));

        verifyNoInteractions(accountApi);
    }

    @Test
    void invalidFieldsAreReportedTogether() throws Exception {
        Map<String, String> form = validForm();
        form.put("email", "not-an-email");
        form.put("phoneNumber", "123");
        form.put("repeatPassword", "Different#1");

        register(form)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(3)))
            .andExpect(jsonPath("$.errors.email.code").value("INVALID_FORMAT"))
            .andExpect(jsonPath("$.errors.phoneNumber.code").value("INVALID_VALUE"))
            .andExpect(jsonPath("$.errors.repeatPassword.code").value("MISMATCH"));

        verifyNoInteractions(accountApi);
    }

    @Test
    void takenIdentifierIsAConflict() throws Exception {
        when(accountApi.checkAccountIdentifierAvailability(any(), any(), any(), any())).thenReturn(emailTaken());

        register(validForm())
            .andExpect(status().isConflict())
            // The field name is the key only, not repeated inside
            .andExpect(jsonPath("$.errors.email.field").doesNotExist())
            .andExpect(jsonPath("$.errors.email.code").value("OCCUPIED"));

        verify(accountApi, never()).createAccount(any());
    }

    @Test
    void identifierTakenDuringCreationIsAlsoAConflict() throws Exception {
        when(accountApi.createAccount(any())).thenReturn(emailTaken());

        register(validForm())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors.email.code").value("OCCUPIED"));
    }

    @Test
    void brokenJsonIsABadRequest() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail", containsString("not valid JSON")));

        verifyNoInteractions(accountApi);
    }

    @Test
    void onlyPostIsAllowed() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void unexpectedFailureDoesNotLeakItsMessage() throws Exception {
        when(accountApi.createAccount(any())).thenThrow(new IllegalStateException("secret internal detail"));

        register(validForm())
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.detail").value("Internal server error occurred. Please try again later."));
    }

    // ---------- SSO sign-in ----------

    @Test
    void ssoSignInGivesANewUserARegistrationToken() throws Exception {
        when(googleClient.redeemSSOToken("good-token")).thenReturn(Optional.of(LAN));
        when(tokenCache.saveSignUp(LAN)).thenReturn("ticket");

        postJson("sso-sign-in", Map.of("token", "good-token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REGISTRATION_REQUIRED"))
            .andExpect(jsonPath("$.registrationToken").value("ticket"))
            .andExpect(jsonPath("$.accessToken").value(nullValue()))
            .andExpect(jsonPath("$.email").value("lan@gmail.com"))
            .andExpect(cookie().doesNotExist("refreshToken"));

        verify(accountApi).checkAccountIdentifierAvailability("lan@gmail.com", null, null, "sub-lan");
        verifyNoInteractions(tokenIssuer);
    }

    @Test
    void ssoSignInLogsInARegisteredGoogleAccount() throws Exception {
        UUID accountId = UUID.randomUUID();
        when(googleClient.redeemSSOToken("good-token")).thenReturn(Optional.of(LAN));
        when(accountApi.findAccountIdByGoogleSubject("sub-lan")).thenReturn(Optional.of(accountId));
        when(tokenIssuer.issue(accountId, "lan@gmail.com", "sub-lan")).thenReturn("access-token");
        when(tokenCache.saveRefreshToken(new RefreshSession(accountId, "lan@gmail.com", "sub-lan"))).thenReturn("refresh-token");

        postJson("sso-sign-in", Map.of("token", "good-token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("LOGGED_IN"))
            .andExpect(jsonPath("$.accessToken").value("access-token"))
            .andExpect(jsonPath("$.registrationToken").value(nullValue()))
            .andExpect(jsonPath("$.email").value("lan@gmail.com"))
            .andExpectAll(refreshCookieIs("refresh-token"))
            // The refresh token travels in the cookie only
            .andExpect(content().string(not(containsString("refresh-token"))));

        // Their own email must not be reported as taken, and no sign-up is started
        verify(accountApi, never()).checkAccountIdentifierAvailability(any(), any(), any(), any());
        verify(tokenCache, never()).saveSignUp(any());
    }

    @Test
    void ssoSignInWithoutATokenDoesNotAskGoogle() throws Exception {
        postJson("sso-sign-in", Map.of())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.token.code").value("REQUIRED"));

        verify(googleClient, never()).redeemSSOToken(anyString());
        verifyNoInteractions(accountApi, tokenCache, tokenIssuer);
    }

    @Test
    void ssoSignInWithARejectedTokenIssuesNoToken() throws Exception {
        postJson("sso-sign-in", Map.of("token", "used-token"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.token.code").value("INVALID_VALUE"));

        verifyNoInteractions(accountApi, tokenCache, tokenIssuer);
    }

    @Test
    void ssoSignInWithAPasswordAccountsEmailIsRejected() throws Exception {
        when(googleClient.redeemSSOToken("good-token")).thenReturn(Optional.of(LAN));
        when(accountApi.checkAccountIdentifierAvailability(any(), any(), any(), any())).thenReturn(emailTaken());

        postJson("sso-sign-in", Map.of("token", "good-token")).andExpect(status().isConflict());

        verifyNoInteractions(tokenCache, tokenIssuer);
    }

    // ---------- refresh ----------

    @Test
    void refreshSwapsTheCookieForANewPair() throws Exception {
        RefreshSession session = new RefreshSession(UUID.randomUUID(), "lan@gmail.com", "sub-lan");
        when(tokenCache.takeRefreshToken("old-token")).thenReturn(Optional.of(session));
        when(tokenIssuer.issue(session.accountId(), "lan@gmail.com", "sub-lan")).thenReturn("new-access");
        when(tokenCache.saveRefreshToken(session)).thenReturn("new-refresh");

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refreshToken", "old-token")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").value("new-access"))
            .andExpect(content().string(not(containsString("new-refresh"))))
            .andExpectAll(refreshCookieIs("new-refresh"));
    }

    // No cookie, an empty one, and one Redis no longer knows (expired or already used)
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "used-or-expired")
    void refreshWithoutAUsableTokenIsRejected(String token) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/v1/auth/refresh");
        if (token != null) {
            request.cookie(new Cookie("refreshToken", token));
        }

        mvc.perform(request)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.detail").value("Your session has ended. Please sign in again"))
            .andExpect(cookie().doesNotExist("refreshToken"));

        verifyNoInteractions(tokenIssuer);
        verify(tokenCache, never()).saveRefreshToken(any());
    }

    // The cookie that a login or a refresh must set
    private static ResultMatcher[] refreshCookieIs(String token) {
        return new ResultMatcher[] {
            cookie().value("refreshToken", token),
            cookie().httpOnly("refreshToken", true),
            cookie().secure("refreshToken", true),
            cookie().path("refreshToken", "/api/v1/auth"),
            cookie().maxAge("refreshToken", 7 * 24 * 60 * 60),
            header().string("Set-Cookie", containsString("SameSite=Strict"))
        };
    }

    // ---------- SSO register ----------

    @Test
    void ssoRegisterCreatesAGoogleAccountFromTheStoredIdentity() throws Exception {
        when(tokenCache.findSignUp("ticket")).thenReturn(Optional.of(LAN));
        Map<String, String> form = validSSOForm();
        form.put("phoneNumber", " 0912345678 ");
        form.put("country", " vn ");
        // Neither of these may be taken from the request
        form.put("email", "someone.else@gmail.com");
        form.put("password", "Sample#Pass1");

        postJson("sso-register", form).andExpect(status().isCreated()).andExpect(content().string(""));

        assertThat(createdAccount()).isEqualTo(new NewAccountRequest(
            "lan@gmail.com", "+84", "912345678", "VN", "Lan Stay", "1 Test Street",
            null, AuthProvider.GOOGLE, Role.USER, true, "sub-lan"));
        verify(tokenCache).deleteSignUp("ticket");
    }

    @Test
    void ssoRegisterWithAnUnknownTokenCreatesNothing() throws Exception {
        postJson("sso-register", validSSOForm())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.registrationToken.code").value("INVALID_VALUE"));

        verifyNoInteractions(accountApi);
    }

    @Test
    void ssoRegisterKeepsTheTokenWhenAFieldIsInvalid() throws Exception {
        when(tokenCache.findSignUp("ticket")).thenReturn(Optional.of(LAN));
        Map<String, String> form = validSSOForm();
        form.put("phoneNumber", "123");
        form.remove("address");

        postJson("sso-register", form)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(2)))
            .andExpect(jsonPath("$.errors.phoneNumber.code").value("INVALID_VALUE"))
            .andExpect(jsonPath("$.errors.address.code").value("REQUIRED"));

        verifyNoInteractions(accountApi);
        verify(tokenCache, never()).deleteSignUp(anyString());
    }

    @Test
    void ssoRegisterKeepsTheTokenWhenThePhoneIsTaken() throws Exception {
        when(tokenCache.findSignUp("ticket")).thenReturn(Optional.of(LAN));
        when(accountApi.checkAccountIdentifierAvailability(any(), any(), any(), any()))
            .thenReturn(List.of(new FieldError("phoneNumber", "OCCUPIED", "taken")));

        postJson("sso-register", validSSOForm()).andExpect(status().isConflict());

        verify(accountApi, never()).createAccount(any());
        verify(tokenCache, never()).deleteSignUp(anyString());
    }

    @Test
    void ssoRegisterKeepsTheTokenWhenCreationFindsAConflict() throws Exception {
        when(tokenCache.findSignUp("ticket")).thenReturn(Optional.of(LAN));
        when(accountApi.createAccount(any())).thenReturn(emailTaken());

        postJson("sso-register", validSSOForm()).andExpect(status().isConflict());

        verify(tokenCache, never()).deleteSignUp(anyString());
    }

    private static Map<String, String> validSSOForm() {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("registrationToken", "ticket");
        form.put("phoneDialCode", "+84");
        form.put("phoneNumber", "0912345678");
        form.put("country", "VN");
        form.put("companyName", "Lan Stay");
        form.put("address", "1 Test Street");
        return form;
    }

    private ResultActions postJson(String endpoint, Map<String, String> body) throws Exception {
        return mvc.perform(post("/api/v1/auth/" + endpoint)
            .contentType(MediaType.APPLICATION_JSON)
            .content(JsonMapper.shared().writeValueAsString(body)));
    }

    private static Map<String, String> validForm() {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("email", "provider@example.com");
        form.put("phoneDialCode", "+84");
        form.put("phoneNumber", "0912345678");
        form.put("country", "VN");
        form.put("companyName", "Acme Stay");
        form.put("address", "1 Test Street");
        form.put("password", "Sample#Pass1");
        form.put("repeatPassword", "Sample#Pass1");
        return form;
    }

    private static List<FieldError> emailTaken() {
        return List.of(new FieldError("email", "OCCUPIED", "taken"));
    }

    private ResultActions register(Map<String, String> form) throws Exception {
        return mvc.perform(post(URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(JsonMapper.shared().writeValueAsString(form)));
    }

    private NewAccountRequest createdAccount() {
        ArgumentCaptor<NewAccountRequest> account = ArgumentCaptor.forClass(NewAccountRequest.class);
        verify(accountApi).createAccount(account.capture());
        return account.getValue();
    }
}
