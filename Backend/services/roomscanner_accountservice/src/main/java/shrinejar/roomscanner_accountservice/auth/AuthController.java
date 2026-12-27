package shrinejar.roomscanner_accountservice.auth;

import java.time.Duration;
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
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_accountservice.auth.dto.AccountRegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.ActivationRequest;
import shrinejar.roomscanner_accountservice.auth.dto.FormSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.FormSignInResponse;
import shrinejar.roomscanner_accountservice.auth.dto.ResendActivationRequest;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshResponse;
import shrinejar.roomscanner_accountservice.auth.dto.SSORegisterForm;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInRequest;
import shrinejar.roomscanner_accountservice.auth.dto.SSOSignInResult;
import shrinejar.roomscanner_accountservice.auth.dto.TokenPair;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private static final String REFRESH_COOKIE_NAME = "refresh-token";

    private final AuthInternalApi authInternalApi;

    AuthController(AuthInternalApi authInternalApi) {
        this.authInternalApi = authInternalApi;
    }

    @PostMapping("/form/register")
    ResponseEntity<Void> formRegister(@RequestBody AccountRegisterForm registerForm) {
        authInternalApi.formRegister(registerForm);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/activate")
    ResponseEntity<Void> activate(@RequestBody ActivationRequest request) {
        authInternalApi.activate(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/activate/resend")
    ResponseEntity<Void> resendActivation(@RequestBody ResendActivationRequest request) {
        authInternalApi.resendActivation(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/form/signin")
    ResponseEntity<FormSignInResponse> formSignIn(@RequestBody FormSignInRequest request) {
        TokenPair tokens = authInternalApi.formSignIn(request);

        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(tokens.refreshToken()))
            .body(new FormSignInResponse(tokens.accessToken()));
    }

    /**
     * Sign in with Google.
     * <p>
     * Redeems the one-time token that Google gave the frontend after the user agreed to sign in.
     * A registered Google account is logged in: the response carries an access token, and the
     * refresh token is set as an HttpOnly {@code refresh-token} cookie for 7 days. A new Google
     * account gets a registration token for the sign-up form, and no cookie.
     * <p>
     * Errors: 400 when {@code token} is missing ({@code REQUIRED}) or Google rejects it
     * ({@code INVALID_VALUE}); 409 when another account already uses the email; 503 when Google,
     * cannot be reached.
     *
     * @param request the token from Google
     * @return {@code status} tells which case it is: {@code LOGGED_IN} (with {@code accessToken})
     *         or {@code REGISTRATION_REQUIRED} (with {@code registrationToken}). The other token is null.
     */
    @PostMapping("/sso/google/signin")
    ResponseEntity<Map<String, Object>> ssoSignIn(@RequestBody SSOSignInRequest request) {
        SSOSignInResult result = authInternalApi.ssoSignIn(request);

        // Build response
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        Map<String, Object> responseBody = new LinkedHashMap<>();
        responseBody.put("status", result.status());
        responseBody.put("registrationToken", result.registrationToken());
        responseBody.put("accessToken", result.accessToken());
        responseBody.put("email", result.email());

        // If refresh token is present, attatch it inside a cookie
        if (result.refreshToken() != null) {
            builder.header(HttpHeaders.SET_COOKIE, buildRefreshCookie(result.refreshToken()));
        }

        return builder.body(responseBody);
    }

    @PostMapping("/sso/google/register")
    ResponseEntity<Void> ssoRegister(@RequestBody SSORegisterForm registerForm) {
        authInternalApi.ssoRegister(registerForm);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/refresh")
    ResponseEntity<RefreshResponse> refresh(@CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshToken) {
        TokenPair tokens = authInternalApi.refresh(refreshToken);

        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(tokens.refreshToken()))
            .body(new RefreshResponse(tokens.accessToken()));
    }

    // The API Gateway revokes the access token before it forwards this request, so only the cookie is used here.
    // It is optional, so signing out works a second time too
    @PostMapping("/signout")
    ResponseEntity<Void> signOut(@CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshToken) {
        authInternalApi.signOut(refreshToken);

        // An empty cookie that has already expired makes the browser delete it
        return ResponseEntity.noContent()
            .header(HttpHeaders.SET_COOKIE, buildRefreshCookie("", Duration.ZERO))
            .build();
    }

    // Build a cookie for storing refresh token
    private String buildRefreshCookie(String refreshToken) {
        return buildRefreshCookie(refreshToken, AuthTokenIssuer.REFRESH_LIFETIME);
    }

    private String buildRefreshCookie(String refreshToken, Duration lifetime) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, refreshToken)
            .httpOnly(true)
            .secure(true)
            .sameSite("Strict")
            .path("/api/v1/auth")
            .maxAge(lifetime)
            .build()
            .toString();
    }
}
