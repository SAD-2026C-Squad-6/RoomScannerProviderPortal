package shrinejar.roomscanner_catalogueservice.provider.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * provider.profile-changed from the Account Service (B1). Only the public fields are read; anything else Account
 * sends (email, phone, residence country, account address) is dropped here and never stored. Fields arrive as
 * text, so a wrong value is reported by {@code ProviderProfileService} rather than failing the parse.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProfileChangedMessage(
    String providerId,
    String companyName,
    String providerType,
    String logoUrl,
    Long version) {}
