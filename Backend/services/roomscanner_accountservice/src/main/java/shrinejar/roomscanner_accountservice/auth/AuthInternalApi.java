package shrinejar.roomscanner_accountservice.auth;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.ActivationRequest;
import shrinejar.roomscanner_accountservice.auth.dto.FormSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.ResendActivationRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResult;
import shrinejar.roomscanner_accountservice.auth.dto.TokenPair;

interface AuthInternalApi {

    void formRegister(AccountRegisterForm registerForm);

    void activate(ActivationRequest request);

    void resendActivation(ResendActivationRequest request);

    TokenPair formSignIn(FormSignInRequest request);

    SSOSignInResult ssoSignIn(SSOSignInRequest request);

    void ssoRegister(SSORegisterForm registerForm);

    TokenPair refresh(String refreshToken);

    void signOut(String refreshToken);
}
