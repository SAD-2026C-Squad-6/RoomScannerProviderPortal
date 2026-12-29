package shrinejar.roomscanner_bookingservice.outcome.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;

/**
 * What became of a paid order.
 *
 * @param bookingId null when the order was rejected, as CP then has no booking
 * @param version one more than the last one CP was told for this order
 * @param cancelledBy CUSTOMER or RECEPTIONIST, null unless it was cancelled
 * @param rejectionReason the contract's code, null unless it was rejected
 */
public record BookingOutcome(
    UUID providerId,
    UUID bookingId,
    String cpOrderId,
    int version,
    BookingStatus status,
    String cancelledBy,
    String rejectionReason,
    String paymentReference,
    OffsetDateTime occurredAt) {}
