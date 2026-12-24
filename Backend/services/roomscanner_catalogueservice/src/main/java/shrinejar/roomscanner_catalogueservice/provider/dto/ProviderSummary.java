package shrinejar.roomscanner_catalogueservice.provider.dto;

import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;

/** The public part of a provider's profile that search and the provider views show. */
public record ProviderSummary(
    UUID providerId,
    String companyName,
    ProviderType providerType,
    String logoUrl,
    long version) {}
