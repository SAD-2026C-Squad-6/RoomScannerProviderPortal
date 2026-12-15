package shrinejar.roomscanner_accountservice.auth;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshResponse;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResult;
import shrinejar.roomscanner_accountservice.auth.dto.TokenPair;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private static final String REFRESH_COOKIE = "refreshToken";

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
    ResponseEntity<Map<String, Object>> ssoSignIn(@RequestBody SSOSignInRequest request) {
        SSOSignInResult result = authInternalApi.ssoSignIn(request);

        // Build response
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", result.status());
        response.put("registrationToken", result.registrationToken());
        response.put("accessToken", result.accessToken());
        response.put("email", result.email());

        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        
        if (result.refreshToken() != null) {
            builder.header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken()));
        }

        return builder.body(response);
    }

    @PostMapping("/sso-register")
    @ResponseStatus(HttpStatus.CREATED)
    void ssoRegister(@RequestBody SSORegisterForm registerForm) {
        authInternalApi.ssoRegister(registerForm);
    }

    @PostMapping("/refresh")
    ResponseEntity<RefreshResponse> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        TokenPair tokens = authInternalApi.refresh(refreshToken);

        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, refreshCookie(tokens.refreshToken()))
            .body(new RefreshResponse(tokens.accessToken()));
    }

    private String refreshCookie(String refreshToken) {
        return ResponseCookie.from(REFRESH_COOKIE, refreshToken)
            .httpOnly(true)          // page scripts cannot read it
            .secure(true)            // HTTPS only; Chrome and Firefox also accept it on http://localhost
            .sameSite("Strict")      // other sites cannot send it
            .path("/api/v1/auth")    // only the auth endpoints receive it
            .maxAge(AccountServiceCache.REFRESH_LIFETIME)
            .build()
            .toString();
    }
}
