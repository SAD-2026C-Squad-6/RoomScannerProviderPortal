package shrinejar.roomscanner_accountservice.auth;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResponse;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final AuthInternalApi authInternalApi;

    AuthController(AuthInternalApi authInternalApi) {
        this.authInternalApi = authInternalApi;
    }

    @PostMapping("/form-register")
    @ResponseStatus(HttpStatus.CREATED)
    void formRegister(@RequestBody AccountRegisterForm registerForm) {
        authInternalApi.formRegister(registerForm);
    }

    @PostMapping("/sso-sign-in")
    SSOSignInResponse ssoSignIn(@RequestBody SSOSignInRequest request) {
        return authInternalApi.ssoSignIn(request);
    }

    @PostMapping("/sso-register")
    @ResponseStatus(HttpStatus.CREATED)
    void ssoRegister(@RequestBody SSORegisterForm registerForm) {
        authInternalApi.ssoRegister(registerForm);
    }
}
