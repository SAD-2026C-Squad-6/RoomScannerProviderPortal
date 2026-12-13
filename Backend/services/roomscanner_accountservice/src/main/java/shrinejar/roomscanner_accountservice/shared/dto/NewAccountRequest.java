package shrinejar.roomscanner_accountservice.shared.dto;

public record NewAccountRequest(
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
