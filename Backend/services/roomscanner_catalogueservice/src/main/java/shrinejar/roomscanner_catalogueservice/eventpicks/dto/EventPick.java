package shrinejar.roomscanner_catalogueservice.eventpicks.dto;

import java.math.BigDecimal;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/**
 * A provider recommended for an event.
 *
 * @param type the agreed code, e.g. HOTEL
 * @param overallRating exactly as CP sent it; null when nobody has rated the provider yet
 * @param pricePerNight the provider's lowest price in the city, and roomName and roomType are that room's. All three
 *        are null when Booking and payment's read model has no price
 */
public record EventPick(
    UUID providerId,
    String name,
    String logoUrl,
    String type,
    BigDecimal overallRating,
    Money pricePerNight,
    String roomName,
    RoomType roomType) {}
