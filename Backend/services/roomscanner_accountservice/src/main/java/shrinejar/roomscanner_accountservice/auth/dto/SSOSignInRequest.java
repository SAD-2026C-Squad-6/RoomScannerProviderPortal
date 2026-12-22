package shrinejar.roomscanner_accountservice.auth.dto;

/**
 * The sign-in request.
 *
 * @param token the one-time token Google gave the frontend after the user agreed to sign in
 */
public record SSOSignInRequest(String token) {}
