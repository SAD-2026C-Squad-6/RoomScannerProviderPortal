package shrinejar.roomscanner_accountservice.account.model;

import java.util.UUID;

import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

/** A row of the accounts table in a shard. */
public record AccountModel(
    UUID id,
    String email,
    String phoneDialCode,
    String phoneNumber,
    String country,
    String companyName,
    String address,
    String passwordHash,
    AuthProvider authProvider,
    Role role,
    boolean emailVerified) {}
