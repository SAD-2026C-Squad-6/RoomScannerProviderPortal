package shrinejar.roomscanner_accountservice.auth;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;

interface AuthInternalApi {

    void formRegister(AccountRegisterForm registerForm);
}
