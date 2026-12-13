package shrinejar.roomscanner_accountservice.auth.dto;

public record AccountRegisterForm(
    String email,
    String phoneDialCode,
    String phoneNumber,
    String country,
    String companyName,
    String address,
    String password,
    String repeatPassword) {}
