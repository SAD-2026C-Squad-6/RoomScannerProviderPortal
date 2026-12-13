package shrinejar.roomscanner_accountservice.auth.helper;

import org.springframework.security.crypto.password.PasswordEncoder;

import shrinejar.roomscanner_accountservice.shared.dto.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.dto.Role;
import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.shared.helper.Normalize;

public final class AccountRegisterFormPreprocessor {

    private AccountRegisterFormPreprocessor() {}

    public static AccountRegisterForm normalize(AccountRegisterForm form) {
        return new AccountRegisterForm(
            Normalize.lower(Normalize.trim(form.email())),
            Normalize.trim(form.phoneDialCode()),
            Normalize.trim(form.phoneNumber()),
            Normalize.upper(Normalize.trim(form.country())),
            Normalize.trim(form.companyName()),
            Normalize.trim(form.address()),
            form.password(),
            form.repeatPassword());
    }

    public static NewAccountRequest toNewAccountRequest(AccountRegisterForm form, PasswordEncoder passwordEncoder) {
        return new NewAccountRequest(
            form.email(),
            form.phoneDialCode(),
            form.phoneNumber(),
            form.country(),
            form.companyName(),
            form.address(),
            passwordEncoder.encode(form.password()),
            AuthProvider.LOCAL,
            Role.USER,
            false);
    }
}
