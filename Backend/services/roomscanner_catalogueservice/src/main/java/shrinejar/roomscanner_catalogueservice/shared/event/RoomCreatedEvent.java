package shrinejar.roomscanner_catalogueservice.shared.event;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * room.created (C3), to Booking and payment on {@link Topics#ROOM_EVENTS}. Booking creates the Sellable
 * Room and its inventory from it and answers room.sellable. The price, currency, starting quantity and
 * package are passed on as the provider entered them and are not stored in the Catalogue.
 * Amounts are in cents; the settlement currency is USD (Agreed, team).
 */
public record RoomCreatedEvent(
    String type,
    UUID roomId,
    UUID providerId,
    UUID branchId,
    String cityId,
    String timeZone,
    long nightlyPrice,
    String currency,
    int startingQuantity,
    UUID packageId,
    OffsetDateTime occurredAt) {

    public static final String TYPE = "room.created";
}
