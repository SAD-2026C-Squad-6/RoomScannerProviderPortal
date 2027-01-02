package shrinejar.roomscanner_bookingservice.booking.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;

/**
 * How a booking ended, for the customer's side. paidAmount is in cents and goes back to the customer in full: the payout
 * says how far that is (see ReturnPayout).
 */
public record CancelledBookingModel(
    UUID bookingId,
    UUID providerId,
    CancelledBy cancelledBy,
    OffsetDateTime cancelledAt,
    String paymentReference,
    long paidAmount,
    String paidCurrency,
    PayoutStatus payoutStatus,
    String payoutRef,
    String payoutFailure,
    int outcomeVersion) {

    /** What the receptionist and the Customer Portal call it. */
    public ShardedId bookingRef() {
        return ShardedId.of(providerId, bookingId);
    }
}
