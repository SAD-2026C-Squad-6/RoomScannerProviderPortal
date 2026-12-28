package shrinejar.roomscanner_bookingservice.room.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * room.created from the Catalogue: a provider created a room and entered what it costs.
 * nightlyPrice is in cents. packageId is null when the provider chose no discount package.
 */
public record RoomCreatedMessage(
    UUID roomId,
    UUID providerId,
    UUID branchId,
    String timeZone,
    Long nightlyPrice,
    String currency,
    Integer startingQuantity,
    UUID packageId,
    OffsetDateTime occurredAt) {

    public static final String TYPE = "room.created";
}
