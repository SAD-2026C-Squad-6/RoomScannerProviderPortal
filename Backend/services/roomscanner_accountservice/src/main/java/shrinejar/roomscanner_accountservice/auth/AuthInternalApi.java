package shrinejar.roomscanner_accountservice.auth;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResult;
import shrinejar.roomscanner_accountservice.auth.dto.TokenPair;

interface AuthInternalApi {

    void formRegister(AccountRegisterForm registerForm);

    SSOSignInResult ssoSignIn(SSOSignInRequest request);

    void ssoRegister(SSORegisterForm registerForm);

    TokenPair refresh(String refreshToken);
}
