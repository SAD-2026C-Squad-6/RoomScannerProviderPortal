package shrinejar.roomscanner_accountservice.account.dto;

import java.util.UUID;

import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.ProviderType;

/** The provider's own profile, as the profile page shows it. */
public record ProfileResponse(
    UUID id,
    String email,
    String phoneDialCode,
    String phoneNumber,
    String country,
    String companyName,
    String address,
    ProviderType providerType,   // null until the provider sets it
    String logoUrl,              // null until a logo is uploaded
    AuthProvider authProvider,
    long version) {}             // sent back with an edit, to notice a change made in between
