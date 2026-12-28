package shrinejar.roomscanner_bookingservice.inventory.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** A price given to a guest, valid until expiresAt. Amounts are in cents; the package is null without a discount. */
public record QuoteModel(
    UUID quoteId,
    UUID providerId,
    UUID roomId,
    LocalDate checkIn,
    LocalDate checkOut,
    int roomQuantity,
    int adults,
    int children,
    boolean premium,
    long nightlyRate,
    UUID packageId,
    String packageName,
    long discountAmount,
    long totalAmount,
    String currency,
    OffsetDateTime expiresAt) {}
