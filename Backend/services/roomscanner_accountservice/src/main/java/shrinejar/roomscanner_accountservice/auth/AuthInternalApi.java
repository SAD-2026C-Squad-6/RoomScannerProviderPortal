package shrinejar.roomscanner_accountservice.auth;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResponse;

interface AuthInternalApi {

    void formRegister(AccountRegisterForm registerForm);

    SSOSignInResponse ssoSignIn(SSOSignInRequest request);

    void ssoRegister(SSORegisterForm registerForm);
}
