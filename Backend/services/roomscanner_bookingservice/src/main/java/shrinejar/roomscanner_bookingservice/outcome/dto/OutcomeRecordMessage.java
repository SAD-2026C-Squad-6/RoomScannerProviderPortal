package shrinejar.roomscanner_bookingservice.outcome.dto;

import java.time.Instant;

import shrinejar.roomscanner_bookingservice.shared.dto.ReturnPayout;

/**
 * A message CP has to confirm, as the contract with CP has it (SharedDocumentation, part 7e). A field with nothing to
 * say is sent as null: CP refuses a message that leaves one out.
 *
 * @param data BookingData or PayoutData, as the operation says
 */
public record OutcomeRecordMessage(
    String schemaVersion,
    String messageId,
    String correlationId,
    String operation,
    String source,
    String target,
    Instant sentAt,
    Object data) {

    public static final String BOOKING_OPERATION = "booking.outcome.record";
    public static final String PAYOUT_OPERATION = "payout.status.record";

    public record BookingData(
        String outcomeId,
        String bookingRef,
        String cpOrderId,
        int version,
        String bookingStatus,
        String cancelledBy,
        String rejectionReason,
        String originalPaymentRef,
        Instant occurredAt) {}

    public record PayoutData(
        String outcomeId,
        String bookingRef,
        String cpOrderId,
        int version,
        String originalPaymentRef,
        ReturnPayout returnPayout,
        Instant occurredAt) {}
}
