package shrinejar.roomscanner_accountservice.auth;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_accountservice.account.AccountExternalApi;
import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;

@Service
class AuthService implements AuthInternalApi {

    private final AccountExternalApi accountExternalApi;

    AuthService(AccountExternalApi accountExternalApi) {
        this.accountExternalApi = accountExternalApi;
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
        errors = accountExternalApi.checkAccountIdentifierAvailability(form.email(), form.phoneDialCode(), form.phoneNumber());
        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }

        // Proceed to create account
        errors = accountExternalApi.createAccount(toNewAccountRequest(form));
        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }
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
        FieldFormatToolset.validateDialCode(form.phoneDialCode(), errors);
        FieldFormatToolset.validatePhoneNumber(form.phoneDialCode(), form.phoneNumber(), errors);
        FieldFormatToolset.validateCountry(form.country(), errors);
        FieldFormatToolset.validateCompanyName(form.companyName(), errors);
        FieldFormatToolset.validateAddress(form.address(), errors);
        FieldFormatToolset.validatePassword(form.password(), errors);
        FieldFormatToolset.validateRepeatPassword(form.password(), form.repeatPassword(), errors);

        return errors;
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
            false);
    }
}
