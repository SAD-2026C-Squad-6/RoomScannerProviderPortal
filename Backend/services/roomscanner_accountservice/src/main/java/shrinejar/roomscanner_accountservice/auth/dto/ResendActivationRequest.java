package shrinejar.roomscanner_accountservice.auth.dto;

/** Asks for a new activation email, with the email or the phone number as at sign-in. When both are sent, the email is used. */
public record ResendActivationRequest(
    String email,
    String phoneDialCode,
    String phoneNumber) {}
