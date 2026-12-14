package shrinejar.roomscanner_accountservice.auth.dto;

public record SSOSignInResponse(
    Status status,
    String registrationToken,
    String email) {

    // LOGGED_IN is added along with SSO login
    public enum Status { REGISTRATION_REQUIRED }
}
