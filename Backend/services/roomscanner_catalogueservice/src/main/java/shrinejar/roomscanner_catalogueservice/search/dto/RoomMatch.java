package shrinejar.roomscanner_catalogueservice.search.dto;

import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;

/** A room that fits the search, with its own score and its provider's: the score of the provider's best room. */
public record RoomMatch(
    UUID roomId,
    int score,
    UUID providerId,
    String companyName,
    ProviderType providerType,
    String logoUrl,
    int providerScore) {}
