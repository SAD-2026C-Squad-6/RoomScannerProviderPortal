package shrinejar.roomscanner_bookingservice.booking.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.dto.Money;

/**
 * An order the guest has already paid on the Customer Portal. cpOrderId is CP's ID of the order, and paymentReference is
 * the payment there; orderedAt is when CP sent the order, so one that waited for us is not too late for its quote.
 */
public record BookingOrder(
    UUID providerId,
    UUID quoteId,
    String cpOrderId,
    String paymentReference,
    Money paid,
    String guestId,
    String guestName,
    OffsetDateTime orderedAt) {}
