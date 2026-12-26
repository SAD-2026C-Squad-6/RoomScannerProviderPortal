package shrinejar.roomscanner_accountservice.account.model;

import java.util.UUID;

import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.ProviderType;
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
    boolean emailVerified,
    ProviderType providerType,   // null until the provider sets it on the profile page
    String logoStorageKey,       // null until a logo is uploaded
    PmsSubscriptionModel pmsSubscription,
    long version) {

    public AccountModel withLogo(String newLogoStorageKey) {
        return new AccountModel(id, email, phoneDialCode, phoneNumber, country, companyName, address, passwordHash,
            authProvider, role, emailVerified, providerType, newLogoStorageKey, pmsSubscription, version);
    }

    public AccountModel withNextVersion() {
        return new AccountModel(id, email, phoneDialCode, phoneNumber, country, companyName, address, passwordHash,
            authProvider, role, emailVerified, providerType, logoStorageKey, pmsSubscription, version + 1);
    }
}
