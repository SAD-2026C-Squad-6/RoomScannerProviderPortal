package shrinejar.roomscanner_accountservice.auth;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_accountservice.account.AccountExternalApi;
import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResponse;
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
    private final RegisterTokenCache registerTokenCache;

    AuthService(
        AccountExternalApi accountExternalApi,
        GoogleClient googleClient,
        RegisterTokenCache registerTokenCache
    ) {
        this.accountExternalApi = accountExternalApi;
        this.googleClient = googleClient;
        this.registerTokenCache = registerTokenCache;
    }

    @Override
    public void formRegister(AccountRegisterForm registerForm) {
        // Normalize the form data
        AccountRegisterForm form = normalize(registerForm);

        Map<String, FieldError> errors;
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
    public SSOSignInResponse ssoSignIn(SSOSignInRequest request) {
        // Ask Google who this code belongs to
        GoogleIdentity identity = Optional.ofNullable(request.code())
            .filter(code -> !code.isBlank())
            .flatMap(googleClient::redeemSSOToken)
            .orElseThrow(() -> rejected("code", "Google sign-in failed. Please try again"));

        // No phone number yet, so only the email and Google account can be checked
        Map<String, FieldError> errors = accountExternalApi.checkAccountIdentifierAvailability(identity.email(), null, null, identity.subject());
        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }

        String token = registerTokenCache.save(identity);
        return new SSOSignInResponse(SSOSignInResponse.Status.REGISTRATION_REQUIRED, token, identity.email());
    }

    @Override
    public void ssoRegister(SSORegisterForm registerForm) {
        // The identity comes from what was stored at sign-in, never from the request
        GoogleIdentity identity = registerTokenCache.find(registerForm.registrationToken())
            .orElseThrow(() -> rejected("registrationToken", "Your sign-up has expired. Sign in with Google again"));

        SSORegisterForm form = normalize(registerForm);

        Map<String, FieldError> errors = new LinkedHashMap<>();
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
        registerTokenCache.delete(form.registrationToken());
    }

    private FieldErrorsException rejected(String field, String message) {
        return FieldErrorsException.invalid(Map.of(field, new FieldError("INVALID_VALUE", message)));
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

    // Passwords are left exactly as typed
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

    // Format problems per field; empty when the form is fine
    private Map<String, FieldError> validate(AccountRegisterForm form) {
        Map<String, FieldError> errors = new LinkedHashMap<>();

        FieldFormatToolset.validateEmail(form.email(), errors);
        validateProfile(form.phoneDialCode(), form.phoneNumber(), form.country(), form.companyName(), form.address(), errors);
        FieldFormatToolset.validatePassword(form.password(), errors);
        FieldFormatToolset.validateRepeatPassword(form.password(), form.repeatPassword(), errors);

        return errors;
    }

    // The rules that form and SSO registration share
    private void validateProfile(String dialCode, String phoneNumber, String country, String companyName, String address,
            Map<String, FieldError> errors) {
        FieldFormatToolset.validateDialCode(dialCode, errors);
        FieldFormatToolset.validatePhoneNumber(dialCode, phoneNumber, errors);
        FieldFormatToolset.validateCountry(country, errors);
        FieldFormatToolset.validateCompanyName(companyName, errors);
        FieldFormatToolset.validateAddress(address, errors);
    }

    private NewAccountRequest toNewAccountRequest(SSORegisterForm form, GoogleIdentity identity) {
        return new NewAccountRequest(
            identity.email(),
            form.phoneDialCode(),
            form.phoneNumber(),
            form.country(),
            form.companyName(),
            form.address(),
            null,                   // SSO accounts have no password
            AuthProvider.GOOGLE,
            Role.USER,
            true,                   // Google has already verified the email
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
            false,
            null);
    }
}
