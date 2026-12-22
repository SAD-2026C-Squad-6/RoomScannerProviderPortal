package shrinejar.roomscanner_accountservice.auth.dto;

/** Activates an account with the token from the link in the activation email. */
public record ActivationRequest(String token) {}
