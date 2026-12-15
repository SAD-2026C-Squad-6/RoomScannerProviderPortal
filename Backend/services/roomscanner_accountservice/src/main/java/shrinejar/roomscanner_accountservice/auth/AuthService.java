package shrinejar.roomscanner_accountservice.auth;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.AccountExternalApi;
import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResult;
import shrinejar.roomscanner_accountservice.auth.dto.TokenPair;
import shrinejar.roomscanner_accountservice.auth.lib.AccessTokenIssuer;
import shrinejar.roomscanner_accountservice.auth.lib.GoogleClient;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;

@Service
class AuthService implements AuthInternalApi {

    private final AccountExternalApi accountExternalApi;

    private final GoogleClient googleClient;
    private final AccountServiceCache accountServiceCache;
    private final AccessTokenIssuer accessTokenIssuer;

    AuthService(
        AccountExternalApi accountExternalApi,
        GoogleClient googleClient,
        AccountServiceCache accountServiceCache,
        AccessTokenIssuer accessTokenIssuer
    ) {
        this.accountExternalApi = accountExternalApi;
        this.googleClient = googleClient;
        this.accountServiceCache = accountServiceCache;
        this.accessTokenIssuer = accessTokenIssuer;
    }

    @Override
    public void formRegister(AccountRegisterForm registerForm) {
        // Normalize the form data
        AccountRegisterForm form = normalize(registerForm);

        List<FieldError> errors;
        // Validate form data format
        errors = validate(form);
        if (!errors.isEmpty()) {
            throw FieldErrorsException.invalid(errors);
        }

        // Grace check on account identifier availability
        errors = accountExternalApi.checkAccountIdentifierAvailability(form.email(), form.phoneDialCode(), form.phoneNumber(), null);
        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }

        // Proceed to create account
        errors = accountExternalApi.createAccount(toNewAccountRequest(form));
        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }
    }

    @Override
    public SSOSignInResult ssoSignIn(SSOSignInRequest request) {
        List<FieldError> errors;
        // Validate the request
        errors = validate(request);
        if (!errors.isEmpty()) {
            throw FieldErrorsException.invalid(errors);
        }

        // Redeem the token
        Optional<GoogleIdentity> userIdentity = googleClient.redeemSSOToken(request.token());
        if (userIdentity.isEmpty()) {
            throw rejected("token", "Google sign-in failed. Please try again");
        }
        GoogleIdentity identity = userIdentity.get();

        // A registered Google account is logged in straight away
        Optional<UUID> accountId = accountExternalApi.findAccountIdByGoogleSubject(identity.subject());
        if (accountId.isPresent()) {
            TokenPair tokens = issueTokens(new RefreshSession(accountId.get(), identity.email(), identity.subject()));
            return new SSOSignInResult(SSOSignInResult.Status.LOGGED_IN, null, tokens.accessToken(), tokens.refreshToken(), identity.email());
        }

        // A new user: check that no account uses this email yet
        errors = accountExternalApi.checkAccountIdentifierAvailability(identity.email(), null, null, identity.subject());
        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }

        // Keep the identity while the user fills in the sign-up form
        String registrationToken = accountServiceCache.saveSignUp(identity);
        return new SSOSignInResult(SSOSignInResult.Status.REGISTRATION_REQUIRED, registrationToken, null, null, identity.email());
    }

    @Override
    public void ssoRegister(SSORegisterForm registerForm) {
        // The identity comes from what was stored at sign-in, never from the request
        Optional<GoogleIdentity> stored = accountServiceCache.findSignUp(registerForm.registrationToken());
        if (stored.isEmpty()) {
            throw rejected("registrationToken", "Your sign-up has expired. Sign in with Google again");
        }
        GoogleIdentity identity = stored.get();

        SSORegisterForm form = normalize(registerForm);

        List<FieldError> errors = new ArrayList<>();
        validateProfile(form.phoneDialCode(), form.phoneNumber(), form.country(), form.companyName(), form.address(), errors);
        if (!errors.isEmpty()) {
            throw FieldErrorsException.invalid(errors);
        }

        errors = accountExternalApi.checkAccountIdentifierAvailability(identity.email(), form.phoneDialCode(), form.phoneNumber(), identity.subject());
        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }

        errors = accountExternalApi.createAccount(toNewAccountRequest(form, identity));
        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }

        // Removed only now, so a rejected phone number can be corrected and sent again
        accountServiceCache.deleteSignUp(form.registrationToken());
    }

    @Override
    public TokenPair refresh(String refreshToken) {
        // No cookie means there is nothing to refresh
        if (refreshToken == null || refreshToken.isBlank()) {
            throw sessionEnded();
        }

        // Use up the token: it works only once
        Optional<RefreshSession> session = accountServiceCache.takeRefreshToken(refreshToken);
        if (session.isEmpty()) {
            throw sessionEnded();
        }

        // Issue the next pair
        return issueTokens(session.get());
    }

    // Both tokens for one session
    private TokenPair issueTokens(RefreshSession session) {
        String accessToken = accessTokenIssuer.issue(session.accountId(), session.email(), session.googleSubject());
        String refreshToken = accountServiceCache.saveRefreshToken(session);
        return new TokenPair(accessToken, refreshToken);
    }

    private ResponseStatusException sessionEnded() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Your session has ended. Please sign in again");
    }

    // Field error helper
    private FieldErrorsException rejected(String field, String message) {
        return FieldErrorsException.invalid(List.of(new FieldError(field, "INVALID_VALUE", message)));
    }

    // Request data cleaners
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

    // Request data format validators
    private List<FieldError> validate(AccountRegisterForm form) {
        List<FieldError> errors = new ArrayList<>();

        FieldFormatToolset.validateEmail(form.email(), errors);
        validateProfile(form.phoneDialCode(), form.phoneNumber(), form.country(), form.companyName(), form.address(), errors);
        FieldFormatToolset.validatePassword(form.password(), errors);
        FieldFormatToolset.validateRepeatPassword(form.password(), form.repeatPassword(), errors);

        return errors;
    }

    private List<FieldError> validate(SSOSignInRequest request) {
        List<FieldError> errors = new ArrayList<>();

        FieldFormatToolset.validateToken(request.token(), errors);

        return errors;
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
