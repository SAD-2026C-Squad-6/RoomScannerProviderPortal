package shrinejar.roomscanner_catalogueservice.search.dto;

import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;

/**
 * A room that fits the search, with its own score and its provider's: the score of the provider's best room.
 *
 * @param searchName the company name as search compares it: lower case, without accents or punctuation
 */
public record RoomMatch(
    UUID roomId,
    int score,
    UUID providerId,
    String companyName,
    String searchName,
    ProviderType providerType,
    String logoUrl,
    int providerScore) {}
