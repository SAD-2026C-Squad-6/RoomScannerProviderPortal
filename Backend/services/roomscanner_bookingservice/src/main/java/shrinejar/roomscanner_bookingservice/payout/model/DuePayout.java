package shrinejar.roomscanner_bookingservice.payout.model;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;

/**
 * A guest's payment that has to go back now, in full. The amount is in cents.
 *
 * @param daysTried whole days since Stripe was first asked, so 0 on the first try
 */
public record DuePayout(
    UUID bookingId,
    UUID providerId,
    BookingStatus bookingStatus,
    String cpOrderId,
    String guestId,
    String paymentReference,
    long paidAmount,
    String paidCurrency,
    int daysTried) {

    /** What the Customer Portal calls the booking, or null for a refused order: it never got a reference for that. */
    public String bookingRef() {
        return bookingStatus == BookingStatus.REJECTED ? null : ShardedId.of(providerId, bookingId).toString();
    }
}
