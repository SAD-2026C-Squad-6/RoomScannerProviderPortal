package shrinejar.roomscanner_accountservice.account.dto;

import shrinejar.roomscanner_accountservice.shared.enums.ProviderType;

/** The profile fields to change. A null field is left as it is. */
public record UpdateProfileRequest(
    String phoneDialCode,
    String phoneNumber,
    String country,
    String companyName,
    String address,
    ProviderType providerType,
    Long version) {}   // the version the provider was looking at
