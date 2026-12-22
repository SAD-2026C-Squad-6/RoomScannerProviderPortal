package shrinejar.roomscanner_accountservice.shared.dto;

import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

public record NewAccountRequest(
    String email,
    String phoneDialCode,
    String phoneNumber,
    String country,
    String companyName,
    String address,
    String password,      // as typed; the account module hashes it. Null for SSO accounts
    AuthProvider authProvider,
    Role role,
    boolean emailVerified,
    String googleSubject) {}   // null for form accounts
