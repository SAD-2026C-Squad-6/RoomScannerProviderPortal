package shrinejar.roomscanner_accountservice.auth.dto;

/** What the service answers to a sign-in. The refresh token (a login only) is for the cookie; the controller leaves it out of the body. The email is only for a new user's sign-up form. */
public record SSOSignInResult(
    Status status,
    String registrationToken,
    String accessToken,
    String refreshToken,
    String email) {

    public enum Status { LOGGED_IN, REGISTRATION_REQUIRED }
}
