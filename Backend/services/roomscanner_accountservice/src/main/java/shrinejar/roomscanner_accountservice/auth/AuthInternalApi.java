package shrinejar.roomscanner_accountservice.auth;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;

interface AuthInternalApi {

    /** Returns when the account is stored; throws FieldErrorsException when the form is rejected. */
    void registerAccountWithForm(AccountRegisterForm registerForm);
}
