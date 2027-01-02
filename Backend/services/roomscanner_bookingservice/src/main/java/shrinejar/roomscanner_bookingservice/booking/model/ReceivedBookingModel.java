package shrinejar.roomscanner_bookingservice.booking.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;

/**
 * A booking for the receptionist's lists, with the status worked out for today. Amounts are in cents. payoutStatus is
 * null unless the guest's money goes back.
 */
public record ReceivedBookingModel(
    UUID bookingId,
    UUID providerId,
    UUID roomId,
    UUID branchId,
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
    String guestName,
    String cpOrderId,
    String paymentReference,
    StayStatus status,
    OffsetDateTime createdAt,
    OffsetDateTime decidedAt,
    OffsetDateTime archivedAt,
    CancelledBy cancelledBy,
    String cancelReason,
    PayoutStatus payoutStatus,
    String payoutFailure) {

    /** What the receptionist and the Customer Portal call it. */
    public ShardedId bookingRef() {
        return ShardedId.of(providerId, bookingId);
    }
}
