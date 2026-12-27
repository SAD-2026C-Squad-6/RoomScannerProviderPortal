package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import java.sql.SQLException;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import shrinejar.roomscanner_accountservice.account.AccountExternalApi;
import shrinejar.roomscanner_accountservice.auth.config.ActivationProperties;
import shrinejar.roomscanner_accountservice.auth.config.LoginProperties;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;
import shrinejar.roomscanner_accountservice.auth.lib.GmailClient;
import shrinejar.roomscanner_accountservice.auth.lib.GoogleClient;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.GlobalExceptionHandler;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.LoginAccount;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;
import tools.jackson.databind.json.JsonMapper;

/** The endpoints with the real controller, service and exception handler; the account module, Google and Redis are faked. */
class AuthControllerTest {

    private static final String REFRESH_COOKIE = "refresh-token";
    private static final String PASSWORD = "Sample#Pass1";
    private static final LoginProperties LOGIN_SETTINGS = new LoginProperties(5, Duration.ofSeconds(60), Duration.ofMinutes(15));

    private static final ActivationProperties ACTIVATION_SETTINGS =
        new ActivationProperties("https://pp.test/activate", Duration.ofHours(24), Duration.ofSeconds(60), 5, Duration.ofHours(24));

    private static final String URL = "/api/v1/auth/form/register";

    private static final GoogleIdentity LAN = new GoogleIdentity("sub-lan", "lan@gmail.com");

    // A mock returns an empty list by default, which means "nothing is taken"
    private final AccountExternalApi accountApi = mock(AccountExternalApi.class);
    // By default Google rejects the token, and no registration or refresh token is known
    private final GoogleClient googleClient = mock(GoogleClient.class);
    private final GmailClient gmailClient = mock(GmailClient.class);
    private final AuthTokenCache tokenCache = mock(AuthTokenCache.class);
    private final AuthTokenIssuer tokenIssuer = mock(AuthTokenIssuer.class);
    // By default no account is locked
    private final LoginAttemptCache attemptCache = mock(LoginAttemptCache.class);
    // By default every account is still waiting, so no email is sent again
    private final ActivationResendCache resendCache = mock(ActivationResendCache.class);
    private final PasswordEncoder passwordEncoder = spy(new BCryptPasswordEncoder(4));   // 4 is the fastest setting

    private final MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new AuthController(new AuthService(
            accountApi, googleClient, gmailClient, tokenCache, tokenIssuer, attemptCache, resendCache, LOGIN_SETTINGS, ACTIVATION_SETTINGS, passwordEncoder)))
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
        doThrow(taken("email")).when(accountApi).checkAccountIdentifierAvailability(any(), any(), any(), any());

        register(validForm())
            .andExpect(status().isConflict())
            // The field name is the key only, not repeated inside
            .andExpect(jsonPath("$.errors.email.field").doesNotExist())
            .andExpect(jsonPath("$.errors.email.code").value("OCCUPIED"));

        verify(accountApi, never()).createAccount(any());
        verifyNoInteractions(gmailClient);
    }

    @Test
    void formRegisterEmailsTheActivationLink() throws Exception {
        UUID accountId = UUID.randomUUID();
        when(accountApi.createAccount(any())).thenReturn(accountId);
        when(tokenIssuer.issueActivationToken(accountId, Duration.ofHours(24))).thenReturn("abc");

        register(validForm()).andExpect(status().isCreated());

        verify(gmailClient).sendActivationEmail(accountId, "provider@example.com", "https://pp.test/activate?token=abc");
    }

    // The account is already saved, so the registration itself worked
    @Test
    void formRegisterSucceedsWithoutAnEmailWhenRedisIsDown() throws Exception {
        when(tokenIssuer.issueActivationToken(any(), any())).thenThrow(new QueryTimeoutException("Redis is down"));

        register(validForm()).andExpect(status().isCreated());

        verifyNoInteractions(gmailClient);
    }

    @Test
    void identifierTakenDuringCreationIsAlsoAConflict() throws Exception {
        doThrow(taken("email")).when(accountApi).createAccount(any());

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
        doThrow(new IllegalStateException("secret internal detail")).when(accountApi).createAccount(any());

        register(validForm())
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.detail").value("Internal server error occurred. Please try again later."));
    }

    // ---------- SSO sign-in ----------

    @Test
    void ssoSignInGivesANewUserARegistrationToken() throws Exception {
        when(googleClient.redeemSSOToken("good-token")).thenReturn(Optional.of(LAN));
        when(tokenIssuer.issueRegistrationToken(LAN)).thenReturn("ticket");

        postJson("sso/google/signin", Map.of("token", "good-token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REGISTRATION_REQUIRED"))
            .andExpect(jsonPath("$.registrationToken").value("ticket"))
            .andExpect(jsonPath("$.accessToken").value(nullValue()))
            .andExpect(jsonPath("$.email").value("lan@gmail.com"))
            .andExpect(cookie().doesNotExist(REFRESH_COOKIE));

        verify(accountApi).checkAccountIdentifierAvailability("lan@gmail.com", null, null, "sub-lan");
        verify(tokenIssuer, never()).issueAccessToken(any(), any());
        verify(tokenIssuer, never()).issueRefreshToken(any());
    }

    @Test
    void ssoSignInLogsInARegisteredGoogleAccount() throws Exception {
        UUID accountId = UUID.randomUUID();
        when(googleClient.redeemSSOToken("good-token")).thenReturn(Optional.of(LAN));
        when(accountApi.findLoginAccountByGoogleSubject("sub-lan"))
            .thenReturn(Optional.of(new LoginAccount(accountId, "lan@gmail.com", null, AuthProvider.GOOGLE, true)));
        when(tokenIssuer.issueAccessToken(accountId, "sub-lan")).thenReturn("access-token");
        when(tokenIssuer.issueRefreshToken(new RefreshSession(accountId, "sub-lan"))).thenReturn("refresh-token");

        postJson("sso/google/signin", Map.of("token", "good-token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("LOGGED_IN"))
            .andExpect(jsonPath("$.accessToken").value("access-token"))
            .andExpect(jsonPath("$.registrationToken").value(nullValue()))
            // A login does not send the email back
            .andExpect(jsonPath("$.email").value(nullValue()))
            .andExpect(content().string(not(containsString("lan@gmail.com"))))
            .andExpectAll(refreshCookieIs("refresh-token"))
            // The refresh token travels in the cookie only
            .andExpect(content().string(not(containsString("refresh-token"))));

        // Their own email must not be reported as taken, and no sign-up is started
        verify(accountApi, never()).checkAccountIdentifierAvailability(any(), any(), any(), any());
        verify(tokenIssuer, never()).issueRegistrationToken(any());
    }

    @Test
    void ssoSignInWithoutATokenDoesNotAskGoogle() throws Exception {
        postJson("sso/google/signin", Map.of())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.token.code").value("REQUIRED"));

        verify(googleClient, never()).redeemSSOToken(anyString());
        verifyNoInteractions(accountApi, tokenCache, tokenIssuer);
    }

    @Test
    void ssoSignInWithARejectedTokenIssuesNoToken() throws Exception {
        postJson("sso/google/signin", Map.of("token", "used-token"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.token.code").value("INVALID_VALUE"));

        verifyNoInteractions(accountApi, tokenCache, tokenIssuer);
    }

    @Test
    void ssoSignInWithAPasswordAccountsEmailIsRejected() throws Exception {
        when(googleClient.redeemSSOToken("good-token")).thenReturn(Optional.of(LAN));
        doThrow(taken("email")).when(accountApi).checkAccountIdentifierAvailability(any(), any(), any(), any());

        postJson("sso/google/signin", Map.of("token", "good-token")).andExpect(status().isConflict());

        verifyNoInteractions(tokenCache, tokenIssuer);
    }

    // ---------- activate ----------

    @Test
    void activateActivatesTheAccountOfTheLink() throws Exception {
        UUID accountId = UUID.randomUUID();
        when(tokenIssuer.findAccountToActivate("abc")).thenReturn(Optional.of(accountId));
        when(accountApi.activateAccount(accountId)).thenReturn(true);

        postJson("activate", Map.of("token", "abc")).andExpect(status().isNoContent()).andExpect(content().string(""));

        verify(accountApi).activateAccount(accountId);
    }

    @Test
    void activateWithAnUnknownTokenOrForAMissingAccountIsRejected() throws Exception {
        when(tokenIssuer.findAccountToActivate("account-is-gone")).thenReturn(Optional.of(UUID.randomUUID()));

        for (String token : List.of("unknown", "account-is-gone")) {
            postJson("activate", Map.of("token", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", aMapWithSize(1)))
                .andExpect(jsonPath("$.errors.token.code").value("INVALID_VALUE"))
                .andExpect(jsonPath("$.errors.token.message").value("This activation link is invalid or has expired"));
        }
    }

    @Test
    void activateWithoutATokenIsRejectedBeforeRedisIsAsked() throws Exception {
        postJson("activate", Map.of())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.token.code").value("REQUIRED"));

        verifyNoInteractions(tokenIssuer, accountApi);
    }

    // ---------- activate/resend ----------

    @Test
    void resendActivationEmailsANewLink() throws Exception {
        LoginAccount account = localAccount(false);
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(account));
        when(resendCache.claimResendWait(account.id(), Duration.ofSeconds(60))).thenReturn(true);
        when(resendCache.addResend(account.id(), Duration.ofHours(24))).thenReturn(5L);
        when(tokenIssuer.issueActivationToken(account.id(), Duration.ofHours(24))).thenReturn("new");

        postJson("activate/resend", Map.of("email", " Minh@Gmail.com "))
            .andExpect(status().isNoContent())
            .andExpect(content().string(""));

        verify(gmailClient).sendActivationEmail(account.id(), "minh@gmail.com", "https://pp.test/activate?token=new");
    }

    // The email goes to the address the account has, whichever identifier the user typed
    @Test
    void resendActivationFindsTheAccountByItsPhoneNumber() throws Exception {
        LoginAccount account = localAccount(false);
        when(accountApi.findLoginAccountByPhone("+84", "912345678")).thenReturn(Optional.of(account));
        when(resendCache.claimResendWait(any(), any())).thenReturn(true);
        when(tokenIssuer.issueActivationToken(any(), any())).thenReturn("new");

        postJson("activate/resend", Map.of("phoneDialCode", "+84", "phoneNumber", "0912345678"))
            .andExpect(status().isNoContent());

        verify(gmailClient).sendActivationEmail(account.id(), "minh@gmail.com", "https://pp.test/activate?token=new");
    }

    // An unknown, a Google and an activated account get the same answer, without an email
    @Test
    void resendActivationSendsNothingToAnAccountThatNeedsNoActivation() throws Exception {
        LoginAccount google = new LoginAccount(UUID.randomUUID(), "lan@gmail.com", null, AuthProvider.GOOGLE, true);
        when(accountApi.findLoginAccountByEmail("lan@gmail.com")).thenReturn(Optional.of(google));
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(localAccount(true)));

        for (String email : List.of("nobody@gmail.com", "lan@gmail.com", "minh@gmail.com")) {
            postJson("activate/resend", Map.of("email", email))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        }

        verifyNoInteractions(resendCache, tokenIssuer, gmailClient);
    }

    @Test
    void resendActivationSendsNothingWhileTheAccountIsWaiting() throws Exception {
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(localAccount(false)));

        postJson("activate/resend", Map.of("email", "minh@gmail.com")).andExpect(status().isNoContent());

        // A request during the wait does not count towards the limit
        verify(resendCache, never()).addResend(any(), any());
        verifyNoInteractions(tokenIssuer, gmailClient);
    }

    @Test
    void resendActivationSendsNothingAfterTooManyEmails() throws Exception {
        LoginAccount account = localAccount(false);
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(account));
        when(resendCache.claimResendWait(any(), any())).thenReturn(true);
        when(resendCache.addResend(account.id(), Duration.ofHours(24))).thenReturn(6L);

        postJson("activate/resend", Map.of("email", "minh@gmail.com")).andExpect(status().isNoContent());

        verifyNoInteractions(tokenIssuer, gmailClient);
    }

    @Test
    void resendActivationReportsMissingAndInvalidFields() throws Exception {
        postJson("activate/resend", Map.of())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(1)))
            .andExpect(jsonPath("$.errors.email.code").value("REQUIRED"));
        postJson("activate/resend", Map.of("email", "not-an-email"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.email.code").value("INVALID_FORMAT"));
        postJson("activate/resend", Map.of("phoneNumber", "0912345678"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(1)))
            .andExpect(jsonPath("$.errors.phoneDialCode.code").value("REQUIRED"));

        verifyNoInteractions(accountApi, resendCache);
    }

    // Unlike at registration, nothing was saved yet, so the user is told that it failed
    @Test
    void resendActivationFailsWhenTheLinkCannotBeSaved() throws Exception {
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(localAccount(false)));
        when(resendCache.claimResendWait(any(), any())).thenReturn(true);
        when(tokenIssuer.issueActivationToken(any(), any())).thenThrow(new QueryTimeoutException("Redis is down"));

        postJson("activate/resend", Map.of("email", "minh@gmail.com")).andExpect(status().isServiceUnavailable());

        verifyNoInteractions(gmailClient);
    }

    // ---------- form/signin ----------

    // A database or Redis that cannot be reached is an outage, not a wrong password, and not a bug
    @ParameterizedTest
    @MethodSource("outages")
    void signInAnswersUnavailableDuringAnOutage(DataAccessException outage) throws Exception {
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenThrow(outage);

        postJson("form/signin", Map.of("email", "minh@gmail.com", "password", PASSWORD))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.detail").value("The service is temporarily unavailable. Please try again later."))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(cookie().doesNotExist(REFRESH_COOKIE));
    }

    static List<DataAccessException> outages() {
        return List.of(
            new CannotGetJdbcConnectionException("the shard is down"),
            new RedisConnectionFailureException("Redis is down"),
            new QueryTimeoutException("no answer in time"));
    }

    // These point to a bug or a broken setup, which trying again does not fix
    @ParameterizedTest
    @MethodSource("failuresThatAreNotOutages")
    void signInAnswersServerErrorForOtherDatabaseFailures(DataAccessException failure) throws Exception {
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenThrow(failure);

        postJson("form/signin", Map.of("email", "minh@gmail.com", "password", PASSWORD))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.detail").value("Internal server error occurred. Please try again later."));
    }

    static List<DataAccessException> failuresThatAreNotOutages() {
        return List.of(
            new BadSqlGrammarException("find account", "SELECT * FROM missing_table", new SQLException("no such table")),
            new RedisSystemException("WRONGTYPE Operation against a key holding the wrong kind of value", null));
    }

    @Test
    void formSignInWithAnEmailReturnsTheTokens() throws Exception {
        LoginAccount account = localAccount(true);
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(account));
        when(attemptCache.addAttempt(account.id(), Duration.ofSeconds(60))).thenReturn(1L);
        when(tokenIssuer.issueAccessToken(account.id(), null)).thenReturn("access");
        when(tokenIssuer.issueRefreshToken(new RefreshSession(account.id(), null))).thenReturn("refresh");

        postJson("form/signin", Map.of("email", " Minh@Gmail.com ", "password", PASSWORD))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", aMapWithSize(1)))
            .andExpect(jsonPath("$.accessToken").value("access"))
            .andExpectAll(refreshCookieIs("refresh"));

        // Earlier wrong passwords no longer count
        verify(attemptCache).deleteAttempts(account.id());
    }

    // The number is looked up in the same form as registration stores it
    @ParameterizedTest
    @ValueSource(strings = {"0912345678", "912345678", " 0912345678 "})
    void formSignInWithAPhoneNumberReturnsTheTokens(String phoneNumber) throws Exception {
        LoginAccount account = localAccount(true);
        when(accountApi.findLoginAccountByPhone("+84", "912345678")).thenReturn(Optional.of(account));
        when(tokenIssuer.issueAccessToken(account.id(), null)).thenReturn("access");
        when(tokenIssuer.issueRefreshToken(new RefreshSession(account.id(), null))).thenReturn("refresh");

        postJson("form/signin", Map.of("phoneDialCode", "+84", "phoneNumber", phoneNumber, "password", PASSWORD))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").value("access"));
    }

    @Test
    void formSignInReportsMissingAndInvalidFields() throws Exception {
        postJson("form/signin", Map.of())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(2)))
            .andExpect(jsonPath("$.errors.email.code").value("REQUIRED"))
            .andExpect(jsonPath("$.errors.password.code").value("REQUIRED"));
        postJson("form/signin", Map.of("email", "not-an-email", "password", "x"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(1)))
            .andExpect(jsonPath("$.errors.email.code").value("INVALID_FORMAT"));
        postJson("form/signin", Map.of("phoneNumber", "0912345678", "password", "x"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(1)))
            .andExpect(jsonPath("$.errors.phoneDialCode.code").value("REQUIRED"));

        verifyNoInteractions(accountApi, attemptCache);
    }

    @Test
    void formSignInGivesUnknownGoogleAndWrongPasswordTheSameAnswer() throws Exception {
        LoginAccount local = localAccount(true);
        LoginAccount google = new LoginAccount(UUID.randomUUID(), "lan@gmail.com", null, AuthProvider.GOOGLE, true);
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(local));
        when(accountApi.findLoginAccountByEmail("lan@gmail.com")).thenReturn(Optional.of(google));
        when(attemptCache.addAttempt(local.id(), Duration.ofSeconds(60))).thenReturn(4L);

        for (String email : List.of("nobody@gmail.com", "lan@gmail.com", "minh@gmail.com")) {
            postJson("form/signin", Map.of("email", email, "password", "Wrong#Pass1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("The email, phone number or password is incorrect"))
                .andExpect(cookie().doesNotExist(REFRESH_COOKIE));
        }

        verify(attemptCache, never()).saveLock(any(), any());
        verify(attemptCache, never()).deleteAttempts(any());
        verifyNoInteractions(tokenIssuer);
    }

    @Test
    void theFifthWrongPasswordLocksTheAccount() throws Exception {
        LoginAccount account = localAccount(true);
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(account));
        when(attemptCache.addAttempt(account.id(), Duration.ofSeconds(60))).thenReturn(5L);

        postJson("form/signin", Map.of("email", "minh@gmail.com", "password", "Wrong#Pass1"))
            .andExpect(status().isTooManyRequests());

        verify(attemptCache).saveLock(account.id(), Duration.ofMinutes(15));
    }

    @Test
    void aLockedAccountIsRefusedEvenWithTheRightPassword() throws Exception {
        LoginAccount account = localAccount(true);
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(account));
        when(attemptCache.isLocked(account.id())).thenReturn(true);

        postJson("form/signin", Map.of("email", "minh@gmail.com", "password", PASSWORD))
            .andExpect(status().isTooManyRequests());

        // Trying again during the lock does not count, so it does not make the lock longer
        verify(attemptCache, never()).addAttempt(any(), any());
        verifyNoInteractions(tokenIssuer);
    }

    // Many guesses at the same time: from the sixth on, the password is not even checked
    @Test
    void moreThanFiveAttemptsAreRefusedWithoutCheckingThePassword() throws Exception {
        LoginAccount account = localAccount(true);
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(account));
        when(attemptCache.addAttempt(account.id(), Duration.ofSeconds(60))).thenReturn(6L);

        postJson("form/signin", Map.of("email", "minh@gmail.com", "password", PASSWORD))
            .andExpect(status().isTooManyRequests());

        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void anAccountThatIsNotActivatedCannotSignIn() throws Exception {
        LoginAccount account = localAccount(false);
        when(accountApi.findLoginAccountByEmail("minh@gmail.com")).thenReturn(Optional.of(account));

        postJson("form/signin", Map.of("email", "minh@gmail.com", "password", PASSWORD))
            .andExpect(status().isForbidden())
            .andExpect(cookie().doesNotExist(REFRESH_COOKIE));
        // With a wrong password, nothing tells that the account is not activated
        postJson("form/signin", Map.of("email", "minh@gmail.com", "password", "Wrong#Pass1"))
            .andExpect(status().isUnauthorized());

        verifyNoInteractions(tokenIssuer);
    }

    // ---------- refresh ----------

    @Test
    void refreshSwapsTheCookieForANewPair() throws Exception {
        RefreshSession session = new RefreshSession(UUID.randomUUID(), "sub-lan");
        when(tokenIssuer.findRefreshSession("old-token")).thenReturn(Optional.of(session));
        when(tokenIssuer.redeemRefreshToken("old-token")).thenReturn(Optional.of(session));
        when(accountApi.findLoginAccountById(session.accountId()))
            .thenReturn(Optional.of(new LoginAccount(session.accountId(), "lan@gmail.com", null, AuthProvider.GOOGLE, true)));
        when(tokenIssuer.issueAccessToken(session.accountId(), "sub-lan")).thenReturn("new-access");
        when(tokenIssuer.issueRefreshToken(session)).thenReturn("new-refresh");

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(REFRESH_COOKIE, "old-token")))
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
            request.cookie(new Cookie(REFRESH_COOKIE, token));
        }

        mvc.perform(request)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.detail").value("Your session has ended. Please sign in again"))
            .andExpect(cookie().doesNotExist(REFRESH_COOKIE));

        verify(tokenIssuer, never()).issueAccessToken(any(), any());
        verify(tokenIssuer, never()).issueRefreshToken(any());
        // Nobody is looked up when there is no usable token
        verify(accountApi, never()).findLoginAccountById(any());
    }

    // Two requests with the same token: both find the session, but only the first can use up the token
    @Test
    void refreshIsRejectedWhenAnotherRequestUsedTheTokenFirst() throws Exception {
        RefreshSession session = new RefreshSession(UUID.randomUUID(), "sub-lan");
        when(tokenIssuer.findRefreshSession("old-token")).thenReturn(Optional.of(session));
        when(accountApi.findLoginAccountById(session.accountId()))
            .thenReturn(Optional.of(new LoginAccount(session.accountId(), "lan@gmail.com", null, AuthProvider.GOOGLE, true)));
        when(tokenIssuer.redeemRefreshToken("old-token")).thenReturn(Optional.empty());

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(REFRESH_COOKIE, "old-token")))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.detail").value("Your session has ended. Please sign in again"))
            .andExpect(cookie().doesNotExist(REFRESH_COOKIE));

        verify(tokenIssuer, never()).issueAccessToken(any(), any());
        verify(tokenIssuer, never()).issueRefreshToken(any());
    }

    // The database is down for a moment: the user must not be logged out by that
    @Test
    void refreshKeepsTheTokenWhenTheAccountCannotBeRead() throws Exception {
        RefreshSession session = new RefreshSession(UUID.randomUUID(), "sub-lan");
        when(tokenIssuer.findRefreshSession("old-token")).thenReturn(Optional.of(session));
        when(accountApi.findLoginAccountById(session.accountId())).thenThrow(new QueryTimeoutException("database down"));

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(REFRESH_COOKIE, "old-token")))
            .andExpect(status().isServiceUnavailable());

        verify(tokenIssuer, never()).redeemRefreshToken(anyString());
    }

    // The session was valid, but its account has been deleted since
    @Test
    void refreshForADeletedAccountIsRejected() throws Exception {
        RefreshSession session = new RefreshSession(UUID.randomUUID(), "sub-lan");
        when(tokenIssuer.findRefreshSession("old-token")).thenReturn(Optional.of(session));
        when(accountApi.findLoginAccountById(session.accountId())).thenReturn(Optional.empty());

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(REFRESH_COOKIE, "old-token")))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.detail").value("Your session has ended. Please sign in again"))
            .andExpect(cookie().doesNotExist(REFRESH_COOKIE));

        verify(tokenIssuer, never()).issueAccessToken(any(), any());
        verify(tokenIssuer, never()).issueRefreshToken(any());
    }

    // The cookie that a login or a refresh must set
    // ---------- sign-out ----------

    @Test
    void signOutEndsTheSessionAndDeletesTheCookie() throws Exception {
        mvc.perform(post("/api/v1/auth/signout")
                .header(HttpHeaders.AUTHORIZATION, "Bearer the-access")
                .cookie(new Cookie(REFRESH_COOKIE, "the-refresh")))
            .andExpect(status().isNoContent())
            .andExpect(content().string(""))
            .andExpectAll(refreshCookieIsDeleted());

        // The access token is left to the API Gateway
        verify(tokenIssuer).revokeRefreshToken("the-refresh");
        verifyNoMoreInteractions(tokenIssuer);
    }

    // For example when the user signs out a second time
    @Test
    void signOutWithoutACookieStillSucceeds() throws Exception {
        mvc.perform(post("/api/v1/auth/signout"))
            .andExpect(status().isNoContent())
            .andExpectAll(refreshCookieIsDeleted());
        mvc.perform(post("/api/v1/auth/signout").cookie(new Cookie(REFRESH_COOKIE, "")))
            .andExpect(status().isNoContent())
            .andExpectAll(refreshCookieIsDeleted());

        verifyNoInteractions(tokenIssuer);
    }

    // The browser keeps the cookie, so the user can sign out again
    @Test
    void signOutFailsAndKeepsTheCookieWhenTheSessionCannotBeEnded() throws Exception {
        doThrow(new QueryTimeoutException("Redis is down")).when(tokenIssuer).revokeRefreshToken("the-refresh");

        mvc.perform(post("/api/v1/auth/signout").cookie(new Cookie(REFRESH_COOKIE, "the-refresh")))
            .andExpect(status().isServiceUnavailable())
            .andExpect(cookie().doesNotExist(REFRESH_COOKIE));
    }

    private static ResultMatcher[] refreshCookieIsDeleted() {
        return new ResultMatcher[] {
            cookie().value(REFRESH_COOKIE, ""),
            cookie().maxAge(REFRESH_COOKIE, 0),
            cookie().httpOnly(REFRESH_COOKIE, true),
            cookie().secure(REFRESH_COOKIE, true),
            cookie().path(REFRESH_COOKIE, "/api/v1/auth"),
            header().string("Set-Cookie", containsString("SameSite=Strict"))
        };
    }

    private static ResultMatcher[] refreshCookieIs(String token) {
        return new ResultMatcher[] {
            cookie().value(REFRESH_COOKIE, token),
            cookie().httpOnly(REFRESH_COOKIE, true),
            cookie().secure(REFRESH_COOKIE, true),
            cookie().path(REFRESH_COOKIE, "/api/v1/auth"),
            cookie().maxAge(REFRESH_COOKIE, 7 * 24 * 60 * 60),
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

        postJson("sso/google/register", form).andExpect(status().isCreated()).andExpect(content().string(""));

        assertThat(createdAccount()).isEqualTo(new NewAccountRequest(
            "lan@gmail.com", "+84", "912345678", "VN", "Lan Stay", "1 Test Street",
            null, AuthProvider.GOOGLE, Role.USER, true, "sub-lan"));
        verify(tokenCache).deleteSignUp("ticket");
        // Google already checked the email
        verifyNoInteractions(gmailClient);
    }

    @Test
    void ssoRegisterWithAnUnknownTokenCreatesNothing() throws Exception {
        postJson("sso/google/register", validSSOForm())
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

        postJson("sso/google/register", form)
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
        doThrow(taken("phoneNumber")).when(accountApi).checkAccountIdentifierAvailability(any(), any(), any(), any());

        postJson("sso/google/register", validSSOForm()).andExpect(status().isConflict());

        verify(accountApi, never()).createAccount(any());
        verify(tokenCache, never()).deleteSignUp(anyString());
    }

    @Test
    void ssoRegisterKeepsTheTokenWhenCreationFindsAConflict() throws Exception {
        when(tokenCache.findSignUp("ticket")).thenReturn(Optional.of(LAN));
        doThrow(taken("email")).when(accountApi).createAccount(any());

        postJson("sso/google/register", validSSOForm()).andExpect(status().isConflict());

        verify(tokenCache, never()).deleteSignUp(anyString());
    }

    @Test
    void ssoRegisterSucceedsEvenWhenTheUsedTokenCannotBeDeleted() throws Exception {
        when(tokenCache.findSignUp("ticket")).thenReturn(Optional.of(LAN));
        doThrow(new QueryTimeoutException("Redis command timed out")).when(tokenCache).deleteSignUp("ticket");

        postJson("sso/google/register", validSSOForm()).andExpect(status().isCreated()).andExpect(content().string(""));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void ssoRegisterWithoutATokenIsRejectedBeforeRedisIsAsked(String token) throws Exception {
        Map<String, String> form = validSSOForm();
        form.put("registrationToken", token);

        postJson("sso/google/register", form)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.registrationToken.code").value("REQUIRED"));

        verifyNoInteractions(tokenCache, accountApi);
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

    private LoginAccount localAccount(boolean activated) {
        return new LoginAccount(UUID.randomUUID(), "minh@gmail.com", new BCryptPasswordEncoder(4).encode(PASSWORD), AuthProvider.LOCAL, activated);
    }

    private static FieldErrorsException taken(String field) {
        return FieldErrorsException.conflict(List.of(new FieldError(field, "OCCUPIED", "taken")));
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
