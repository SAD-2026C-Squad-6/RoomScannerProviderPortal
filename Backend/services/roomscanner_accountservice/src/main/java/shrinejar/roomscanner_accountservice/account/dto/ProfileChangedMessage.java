package shrinejar.roomscanner_accountservice.account.dto;

import java.util.UUID;

import shrinejar.roomscanner_accountservice.shared.enums.ProviderType;

/** The public part of a profile, sent to the Catalogue after every change. */
public record ProfileChangedMessage(
    UUID providerId,
    String companyName,
    ProviderType providerType,
    String logoUrl,   // null when there is no logo
    long version) {}
