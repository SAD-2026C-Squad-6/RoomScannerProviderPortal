package shrinejar.roomscanner_accountservice.auth.dto;

import java.util.UUID;

/** What a refresh token stands for: everything needed to create the next access token. */
public record RefreshSession(
    UUID accountId,
    String email,
    String googleSubject) {}   // null for a password login
