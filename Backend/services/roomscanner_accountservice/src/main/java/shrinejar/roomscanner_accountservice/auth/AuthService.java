package shrinejar.roomscanner_accountservice.auth;

import java.util.Map;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_accountservice.account.AccountExternalApi;
import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.helper.AccountRegisterFormPreprocessor;
import shrinejar.roomscanner_accountservice.auth.helper.AccountRegisterFormValidator;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;

@Service
class AuthService implements AuthInternalApi {

    private final AccountExternalApi accountExternalApi;
    private final PasswordEncoder passwordEncoder;

    AuthService(AccountExternalApi accountExternalApi, PasswordEncoder passwordEncoder) {
        this.accountExternalApi = accountExternalApi;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void registerAccountWithForm(AccountRegisterForm registerForm) {
        AccountRegisterForm form = AccountRegisterFormPreprocessor.normalize(registerForm);

        Map<String, FieldError> errors = AccountRegisterFormValidator.validate(form);
        if (!errors.isEmpty()) {
            throw FieldErrorsException.invalid(errors);
        }

        // Checked before hashing the password, which is slow on purpose
        accountExternalApi.ensureIdentifiersFree(form.email(), form.phoneDialCode(), form.phoneNumber());

        accountExternalApi.createAccount(AccountRegisterFormPreprocessor.toNewAccountRequest(form, passwordEncoder));
    }
}
