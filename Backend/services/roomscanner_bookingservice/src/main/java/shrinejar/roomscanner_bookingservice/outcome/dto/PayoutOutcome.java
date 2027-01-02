package shrinejar.roomscanner_bookingservice.outcome.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.dto.ReturnPayout;

/**
 * Where a customer's money is on its way back.
 *
 * @param bookingId null when the order was rejected, as CP then has no booking
 * @param version one more than the last one CP was told for this order
 */
public record PayoutOutcome(
    UUID providerId,
    UUID bookingId,
    String cpOrderId,
    int version,
    String paymentReference,
    ReturnPayout returnPayout,
    OffsetDateTime occurredAt) {}
