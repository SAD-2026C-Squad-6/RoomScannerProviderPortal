package shrinejar.roomscanner_accountservice.auth.dto;

public record SSORegisterForm(
    String registrationToken,
    String phoneDialCode,
    String phoneNumber,
    String country,
    String companyName,
    String address) {}
