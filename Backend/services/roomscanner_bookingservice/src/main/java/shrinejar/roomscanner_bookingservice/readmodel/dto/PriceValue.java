package shrinejar.roomscanner_bookingservice.readmodel.dto;

import java.time.Instant;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.readmodel.model.RoomSnapshot;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;

/**
 * What price:v1:{roomId} holds, as JSON. The Catalogue reads it (InternalAPIListings.md, "Prices and free rooms"), so
 * a field may be added but never changed or removed.
 *
 * @param discount null without a running discount package
 */
public record PriceValue(
    long version,
    boolean closed,
    Money pricePerNight,
    int baseQuantity,
    Discount discount,
    Instant asOf) {

    /** currency and effectiveUntil are always null: every package is a percentage and runs until it is cancelled. */
    public record Discount(UUID packageId, String name, String type, int value, String currency, Instant effectiveUntil) {}

    public static PriceValue of(RoomSnapshot room, Instant asOf) {
        Discount discount = room.packageId() == null ? null
            : new Discount(room.packageId(), room.packageName(), "PERCENT", room.percentOff(), null, null);
        return new PriceValue(room.version(), room.status() == RoomStatus.CLOSED,
            new Money(room.nightlyRate(), room.currency()), room.baseQuantity(), discount, asOf);
    }
}
