package shrinejar.roomscanner_bookingservice.payout.model;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;

/**
 * What a message to the Customer Portal about a return says of the order. The amount is in cents.
 *
 * @param outcomeVersion the version of that message
 */
public record PaidOrder(
    UUID providerId,
    BookingStatus status,
    String cpOrderId,
    String paymentReference,
    long paidAmount,
    String paidCurrency,
    int outcomeVersion) {}
