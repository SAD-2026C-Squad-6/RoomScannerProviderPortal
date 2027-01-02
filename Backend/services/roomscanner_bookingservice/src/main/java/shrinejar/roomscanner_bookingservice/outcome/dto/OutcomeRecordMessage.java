package shrinejar.roomscanner_bookingservice.outcome.dto;

import java.time.Instant;

/**
 * booking.outcome.record as the contract with CP has it (SharedDocumentation, part 7e). A field with nothing to say is
 * sent as null: CP refuses a message that leaves one out.
 */
public record OutcomeRecordMessage(
    String schemaVersion,
    String messageId,
    String correlationId,
    String operation,
    String source,
    String target,
    Instant sentAt,
    Data data) {

    public static final String OPERATION = "booking.outcome.record";

    public record Data(
        String outcomeId,
        String bookingRef,
        String cpOrderId,
        int version,
        String bookingStatus,
        String cancelledBy,
        String rejectionReason,
        String originalPaymentRef,
        Instant occurredAt) {}
}
