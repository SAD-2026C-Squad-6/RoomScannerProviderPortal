package shrinejar.roomscanner_accountservice.auth.dto;

/** What Google vouches for: the permanent user ID and the current email. */
public record GoogleIdentity(String subject, String email) {}
