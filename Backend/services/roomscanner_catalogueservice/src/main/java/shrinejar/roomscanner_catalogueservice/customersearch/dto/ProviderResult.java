package shrinejar.roomscanner_catalogueservice.customersearch.dto;

import java.util.List;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/**
 * A provider in CP's search results, with its rooms that match. Only its public profile: no ratings, which CP owns,
 * and nothing private from its account. Prices and quantities are null when Booking and payment's read model cannot
 * tell them: CP shows "check availability" then.
 *
 * @param type the agreed code, e.g. HOMESTAY; as JSON a ProviderType would be its label, which our own frontend shows
 */
public record ProviderResult(
    UUID providerId,
    String name,
    String type,
    String logoUrl,
    List<RoomType> roomTypes,
    List<Amenity> amenities,
    Money lowestPricePerNight,
    Money highestPricePerNight,
    Integer quantityAvailable,
    List<RoomSummary> roomSummaries) {

    public record RoomSummary(
        UUID roomId,
        RoomType roomType,
        Integer quantityAvailable,
        Money pricePerNight) {}
}
