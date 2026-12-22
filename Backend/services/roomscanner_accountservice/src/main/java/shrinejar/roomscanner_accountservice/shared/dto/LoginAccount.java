package shrinejar.roomscanner_accountservice.shared.dto;

import java.util.UUID;

import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;

/** What a password login needs to know about an account. The hash is only compared with the typed password. */
public record LoginAccount(
    UUID id,
    String email,
    String passwordHash,   // null for a Google account
    AuthProvider authProvider,
    boolean emailVerified) {}
