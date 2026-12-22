package shrinejar.roomscanner_accountservice.auth;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.AccountExternalApi;
import shrinejar.roomscanner_accountservice.auth.config.ActivationProperties;
import shrinejar.roomscanner_accountservice.auth.config.LoginProperties;
import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.ActivationRequest;
import shrinejar.roomscanner_accountservice.auth.dto.FormSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;
import shrinejar.roomscanner_accountservice.auth.dto.ResendActivationRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResult;
import shrinejar.roomscanner_accountservice.auth.dto.TokenPair;
import shrinejar.roomscanner_accountservice.auth.lib.GmailClient;
import shrinejar.roomscanner_accountservice.auth.lib.GoogleClient;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.LoginAccount;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;

@Service
@EnableConfigurationProperties({LoginProperties.class, ActivationProperties.class})
class AuthService implements AuthInternalApi {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    // External beans
    private final AccountExternalApi accountExternalApi;

    // Internal beans
    private final GoogleClient googleClient;
    private final GmailClient gmailClient;
    private final AuthTokenCache authTokenCache;
    private final AuthTokenIssuer authTokenIssuer;
    private final LoginAttemptCache loginAttemptCache;
    private final ActivationResendCache activationResendCache;
    private final LoginProperties loginProperties;
    private final ActivationProperties activationProperties;
    private final PasswordEncoder passwordEncoder;

    AuthService(
        AccountExternalApi accountExternalApi,
        GoogleClient googleClient,
        GmailClient gmailClient,
        AuthTokenCache authTokenCache,
        AuthTokenIssuer authTokenIssuer,
        LoginAttemptCache loginAttemptCache,
        ActivationResendCache activationResendCache,
        LoginProperties loginProperties,
        ActivationProperties activationProperties,
        PasswordEncoder passwordEncoder
    ) {
        this.accountExternalApi = accountExternalApi;
        this.googleClient = googleClient;
        this.gmailClient = gmailClient;
        this.authTokenCache = authTokenCache;
        this.authTokenIssuer = authTokenIssuer;
        this.loginAttemptCache = loginAttemptCache;
        this.activationResendCache = activationResendCache;
        this.loginProperties = loginProperties;
        this.activationProperties = activationProperties;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void formRegister(AccountRegisterForm registerForm) {
        // Normalize the form data
        AccountRegisterForm form = normalize(registerForm);

        // Validate form data format
        validate(form);

        // Grace check on account identifier availability
        accountExternalApi.checkAccountIdentifierAvailability(form.email(), form.phoneDialCode(), form.phoneNumber(), null);

        // Proceed to create account
        UUID accountId = accountExternalApi.createAccount(toNewAccountRequest(form));

        // Email the activation link. The account is already saved, so a failure here does not fail the registration
        try {
            emailActivationLink(accountId, form.email());
        } catch (DataAccessException e) {
            log.warn("Redis is unavailable, so account {} got no activation email: {}", accountId, e.getMessage());
        }
    }

    @Override
    public void activate(ActivationRequest request) {
        // Validate the request data
        validate(request);

        // Find the account the link was sent to, and activate it.
        // The token stays valid until it expires, so opening the link twice is not an error
        Optional<UUID> accountId = authTokenIssuer.findAccountToActivate(request.token());
        if (accountId.isEmpty() || !accountExternalApi.activateAccount(accountId.get())) {
            throw rejected("token", "This activation link is invalid or has expired");
        }
    }

    @Override
    public void resendActivation(ResendActivationRequest resendRequest) {
        // Normalize the request data
        ResendActivationRequest request = normalize(resendRequest);

        // Validate the request data
        validate(request);

        // Only a password account that is not activated yet gets an email.
        // Every other account gets the same answer without an email, so the frontend shows one message for all
        Optional<LoginAccount> found = findAccount(request.email(), request.phoneDialCode(), request.phoneNumber());
        if (found.isEmpty() || found.get().passwordHash() == null || found.get().emailVerified()) {
            return;
        }
        LoginAccount account = found.get();

        // One email per wait, so clicking twice sends one email
        if (!activationResendCache.claimResendWait(account.id(), activationProperties.resendWait())) {
            return;
        }

        // A few emails per window, so nobody can flood the inbox or use up the Gmail sending limit
        long resends = activationResendCache.addResend(account.id(), activationProperties.resendWindow());
        if (resends > activationProperties.maxResends()) {
            log.info("Account {} asked for too many activation emails, so no email was sent", account.id());
            return;
        }

        // Email a new link. Earlier links keep working until they expire
        emailActivationLink(account.id(), account.email());
    }

    @Override
    public TokenPair formSignIn(FormSignInRequest signInRequest) {
        // Normalize the request data
        FormSignInRequest request = normalize(signInRequest);

        // Validate the request data
        validate(request);

        // Find the account. A Google account has no password, so it gets the same answer as an unknown account
        Optional<LoginAccount> found = findAccount(request.email(), request.phoneDialCode(), request.phoneNumber());
        if (found.isEmpty() || found.get().passwordHash() == null) {
            throw wrongCredentials();
        }
        LoginAccount account = found.get();

        // A locked account is refused, even with the right password
        if (loginAttemptCache.isLocked(account.id())) {
            throw accountLocked();
        }

        // Count the attempt before checking the password, so many guesses at the same time cannot pass the limit
        long attempts = loginAttemptCache.addAttempt(account.id(), loginProperties.attemptLifetime());
        if (attempts > loginProperties.maxAttempts()) {
            throw accountLocked();
        }

        // Check the password. The last allowed attempt locks the account when it is wrong
        if (!passwordEncoder.matches(request.password(), account.passwordHash())) {
            if (attempts == loginProperties.maxAttempts()) {
                loginAttemptCache.saveLock(account.id(), loginProperties.lockLifetime());
                throw accountLocked();
            }
            throw wrongCredentials();
        }

        // The password is right, so the earlier wrong ones no longer count
        loginAttemptCache.deleteAttempts(account.id());

        // Said only after the right password, so strangers do not learn about it
        if (!account.emailVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your account is not activated yet. Please open the link in the activation email");
        }

        // Issue the tokens. A password login has no Google subject
        return issueTokens(new RefreshSession(account.id(), null));
    }

    @Override
    public SSOSignInResult ssoSignIn(SSOSignInRequest request) {
        // Validate the request data
        validate(request);

        // Redeem the google token
        Optional<GoogleIdentity> redeemOutcome = googleClient.redeemSSOToken(request.token());
        if (redeemOutcome.isEmpty()) {
            throw rejected("token", "Google sign-in failed. Please try again");
        }
        GoogleIdentity userIdentity = redeemOutcome.get();

        // A registered Google account is logged in straight away
        Optional<LoginAccount> account = accountExternalApi.findLoginAccountByGoogleSubject(userIdentity.subject());
        if (account.isPresent()) {
            TokenPair tokens = issueTokens(new RefreshSession(account.get().id(), userIdentity.subject()));
            return new SSOSignInResult(SSOSignInResult.Status.LOGGED_IN, null, tokens.accessToken(), tokens.refreshToken(), null);
        }

        // A new user: check that no account uses this email yet
        accountExternalApi.checkAccountIdentifierAvailability(userIdentity.email(), null, null, userIdentity.subject());

        // Keep the identity while the user fills in the sign-up form
        String registrationToken = authTokenIssuer.issueRegistrationToken(userIdentity);
        return new SSOSignInResult(SSOSignInResult.Status.REGISTRATION_REQUIRED, registrationToken, null, null, userIdentity.email());
    }

    @Override
    public void ssoRegister(SSORegisterForm registerForm) {
        // Normalize the form data
        SSORegisterForm form = normalize(registerForm);

        // Validate form data format
        validate(form);

        // The identity comes from what was stored at sign-in, never from the request
        Optional<GoogleIdentity> stored = authTokenCache.findSignUp(form.registrationToken());
        if (stored.isEmpty()) {
            throw rejected("registrationToken", "Your sign-up has expired. Sign in with Google again");
        }
        GoogleIdentity identity = stored.get();

        // Grace check on account identifier availability
        accountExternalApi.checkAccountIdentifierAvailability(identity.email(), form.phoneDialCode(), form.phoneNumber(), identity.subject());

        // Proceed to create account
        accountExternalApi.createAccount(toNewAccountRequest(form, identity));

        // Removed only now, so a rejected phone number can be corrected and sent again
        try {
            authTokenCache.deleteSignUp(form.registrationToken());
        } catch (DataAccessException e) {
            // The account is saved, so this is still a success. The token expires by itself within 10 minutes
            log.warn("Redis is unavailable, so a used registration token was not deleted: {}", e.getMessage());
        }
    }

    @Override
    public TokenPair refresh(String refreshToken) {
        // No cookie means there is nothing to refresh
        if (refreshToken == null || refreshToken.isBlank()) {
            throw sessionEnded();
        }

        // Look up the session, but keep the token for now: if reading the account fails, the user can try again
        Optional<RefreshSession> session = authTokenIssuer.findRefreshSession(refreshToken);
        if (session.isEmpty()) {
            throw sessionEnded();
        }

        // The account may have been deleted since the session began
        Optional<LoginAccount> account = accountExternalApi.findLoginAccountById(session.get().accountId());
        if (account.isEmpty()) {
            throw sessionEnded();
        }

        // Use up the token: it works only once, so only one of two simultaneous requests gets past this
        if (authTokenIssuer.redeemRefreshToken(refreshToken).isEmpty()) {
            throw sessionEnded();
        }

        // Issue the next pair
        return issueTokens(session.get());
    }

    // The API Gateway has already revoked the access token. This ends the session, so no new access token can be made from it
    @Override
    public void signOut(String refreshToken) {
        // No cookie means there is no session to end
        if (FieldFormatToolset.isBlank(refreshToken)) {
            return;
        }
        authTokenIssuer.revokeRefreshToken(refreshToken);
    }

    private TokenPair issueTokens(RefreshSession session) {
        String accessToken = authTokenIssuer.issueAccessToken(session.accountId(), session.googleSubject());
        String refreshToken = authTokenIssuer.issueRefreshToken(session);
        return new TokenPair(accessToken, refreshToken);
    }

    // Saves a new activation token and emails its link. Gmail is called in the background, so only Redis can fail here
    private void emailActivationLink(UUID accountId, String email) {
        String token = authTokenIssuer.issueActivationToken(accountId, activationProperties.linkLifetime());
        gmailClient.sendActivationEmail(accountId, email, activationProperties.pageUrl() + "?token=" + token);
    }

    // When both are given, the email is used
    private Optional<LoginAccount> findAccount(String email, String phoneDialCode, String phoneNumber) {
        if (!FieldFormatToolset.isBlank(email)) {
            return accountExternalApi.findLoginAccountByEmail(email);
        }
        return accountExternalApi.findLoginAccountByPhone(phoneDialCode, phoneNumber);
    }

    private ResponseStatusException wrongCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "The email, phone number or password is incorrect");
    }

    private ResponseStatusException accountLocked() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many failed sign-ins. This account is locked for now. Please try again later");
    }

    private ResponseStatusException sessionEnded() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Your session has ended. Please sign in again");
    }

    // Field error helper
    private FieldErrorsException rejected(String field, String message) {
        return FieldErrorsException.invalid(List.of(new FieldError(field, "INVALID_VALUE", message)));
    }

    // Request data cleaners
    private FormSignInRequest normalize(FormSignInRequest request) {
        return new FormSignInRequest(
            FieldFormatToolset.lower(FieldFormatToolset.trim(request.email())),
            FieldFormatToolset.trim(request.phoneDialCode()),
            FieldFormatToolset.normalizePhoneNumber(FieldFormatToolset.trim(request.phoneDialCode()), FieldFormatToolset.trim(request.phoneNumber())),
            request.password());
    }

    private ResendActivationRequest normalize(ResendActivationRequest request) {
        return new ResendActivationRequest(
            FieldFormatToolset.lower(FieldFormatToolset.trim(request.email())),
            FieldFormatToolset.trim(request.phoneDialCode()),
            FieldFormatToolset.normalizePhoneNumber(FieldFormatToolset.trim(request.phoneDialCode()), FieldFormatToolset.trim(request.phoneNumber())));
    }

    private SSORegisterForm normalize(SSORegisterForm form) {
        return new SSORegisterForm(
            form.registrationToken(),
            FieldFormatToolset.trim(form.phoneDialCode()),
            FieldFormatToolset.normalizePhoneNumber(FieldFormatToolset.trim(form.phoneDialCode()), FieldFormatToolset.trim(form.phoneNumber())),
            FieldFormatToolset.upper(FieldFormatToolset.trim(form.country())),
            FieldFormatToolset.trim(form.companyName()),
            FieldFormatToolset.trim(form.address()));
    }

    private AccountRegisterForm normalize(AccountRegisterForm form) {
        return new AccountRegisterForm(
            FieldFormatToolset.lower(FieldFormatToolset.trim(form.email())),
            FieldFormatToolset.trim(form.phoneDialCode()),
            FieldFormatToolset.normalizePhoneNumber(FieldFormatToolset.trim(form.phoneDialCode()), FieldFormatToolset.trim(form.phoneNumber())),
            FieldFormatToolset.upper(FieldFormatToolset.trim(form.country())),
            FieldFormatToolset.trim(form.companyName()),
            FieldFormatToolset.trim(form.address()),
            form.password(),
            form.repeatPassword());
    }

    // Request data format validators. Each one throws a 400 that lists every invalid field
    private void validate(AccountRegisterForm form) {
        List<FieldError> errors = new ArrayList<>();

        FieldFormatToolset.validateEmail(form.email(), errors);
        validateProfile(form.phoneDialCode(), form.phoneNumber(), form.country(), form.companyName(), form.address(), errors);
        FieldFormatToolset.validatePassword(form.password(), errors);
        FieldFormatToolset.validateRepeatPassword(form.password(), form.repeatPassword(), errors);

        throwIfInvalid(errors);
    }

    private void validate(ActivationRequest request) {
        List<FieldError> errors = new ArrayList<>();
        FieldFormatToolset.validateToken(request.token(), errors);
        throwIfInvalid(errors);
    }

    private void validate(FormSignInRequest request) {
        List<FieldError> errors = new ArrayList<>();
        validateEmailOrPhone(request.email(), request.phoneDialCode(), request.phoneNumber(), errors);
        FieldFormatToolset.validateSignInPassword(request.password(), errors);
        throwIfInvalid(errors);
    }

    private void validate(ResendActivationRequest request) {
        List<FieldError> errors = new ArrayList<>();
        validateEmailOrPhone(request.email(), request.phoneDialCode(), request.phoneNumber(), errors);
        throwIfInvalid(errors);
    }

    // Without a phone number the email is required. When both are given, only the email is checked, because only it is used
    private void validateEmailOrPhone(String email, String phoneDialCode, String phoneNumber, List<FieldError> errors) {
        boolean hasEmail = !FieldFormatToolset.isBlank(email);
        boolean hasPhone = !FieldFormatToolset.isBlank(phoneDialCode) || !FieldFormatToolset.isBlank(phoneNumber);
        if (hasEmail || !hasPhone) {
            FieldFormatToolset.validateEmail(email, errors);
        } else {
            FieldFormatToolset.validateDialCode(phoneDialCode, errors);
            FieldFormatToolset.validatePhoneNumber(phoneDialCode, phoneNumber, errors);
        }
    }

    private void validate(SSORegisterForm form) {
        List<FieldError> errors = new ArrayList<>();

        FieldFormatToolset.validateRegistrationToken(form.registrationToken(), errors);
        validateProfile(form.phoneDialCode(), form.phoneNumber(), form.country(), form.companyName(), form.address(), errors);

        throwIfInvalid(errors);
    }

    private void validate(SSOSignInRequest request) {
        List<FieldError> errors = new ArrayList<>();

        FieldFormatToolset.validateToken(request.token(), errors);

        throwIfInvalid(errors);
    }

    private void throwIfInvalid(List<FieldError> errors) {
        if (!errors.isEmpty()) {
            throw FieldErrorsException.invalid(errors);
        }
    }

    private void validateProfile(String dialCode, String phoneNumber, String country, String companyName, String address,
            List<FieldError> errors) {
        FieldFormatToolset.validateDialCode(dialCode, errors);
        FieldFormatToolset.validatePhoneNumber(dialCode, phoneNumber, errors);
        FieldFormatToolset.validateCountry(country, errors);
        FieldFormatToolset.validateCompanyName(companyName, errors);
        FieldFormatToolset.validateAddress(address, errors);
    }

    // DTO builders
    private NewAccountRequest toNewAccountRequest(SSORegisterForm form, GoogleIdentity identity) {
        return new NewAccountRequest(
            identity.email(),
            form.phoneDialCode(),
            form.phoneNumber(),
            form.country(),
            form.companyName(),
            form.address(),
            null,        // SSO account have no password
            AuthProvider.GOOGLE,
            Role.USER,
            true,   // SSO account email is already verified
            identity.subject());
    }

    private NewAccountRequest toNewAccountRequest(AccountRegisterForm form) {
        return new NewAccountRequest(
            form.email(),
            form.phoneDialCode(),
            form.phoneNumber(),
            form.country(),
            form.companyName(),
            form.address(),
            form.password(),
            AuthProvider.LOCAL,
            Role.USER,
            false,  // Form registered account email is not verified by default
            null);  // Form registered account have no Google subject
    }
}
