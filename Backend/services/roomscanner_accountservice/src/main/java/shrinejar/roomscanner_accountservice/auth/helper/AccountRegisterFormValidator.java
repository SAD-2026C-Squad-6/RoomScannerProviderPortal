package shrinejar.roomscanner_accountservice.auth.helper;

import java.util.LinkedHashMap;
import java.util.Map;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.helper.Validate;

public final class AccountRegisterFormValidator {

    private AccountRegisterFormValidator() {}

    /** Format problems per field; empty when the form is fine. */
    public static Map<String, FieldError> validate(AccountRegisterForm form) {
        Map<String, FieldError> errors = new LinkedHashMap<>();

        Validate.email(form.email(), errors);
        Validate.dialCode(form.phoneDialCode(), errors);
        Validate.phoneNumber(form.phoneNumber(), errors);
        Validate.country(form.country(), errors);
        Validate.companyName(form.companyName(), errors);
        Validate.address(form.address(), errors);
        Validate.password(form.password(), errors);
        Validate.repeatPassword(form.password(), form.repeatPassword(), errors);

        return errors;
    }
}
