package shrinejar.roomscanner_accountservice.auth.dto;

/** Sign in with an email, or with a phone number and its dialing code. When both are sent, the email is used. */
public record FormSignInRequest(
    String email,
    String phoneDialCode,
    String phoneNumber,
    String password) {}
