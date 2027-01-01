package shrinejar.roomscanner_bookingservice.booking.dto;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import shrinejar.roomscanner_bookingservice.booking.model.CancelledBookingModel;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;

/**
 * The answer to booking.cancel, as the contract with CP has it (SharedDocumentation, part 7d). A field with nothing to
 * say is sent as null, never left out.
 *
 * @param cancelledBy CUSTOMER or RECEPTIONIST
 * @param originalPaymentRef the customer's payment, which stays with the booking
 * @param version the number of this change of the order, one more than the last one CP was told
 */
public record CancellationReply(
    String bookingRef,
    String bookingStatus,
    String cancelledBy,
    Instant cancelledAt,
    String originalPaymentRef,
    int version,
    ReturnPayout returnPayout) {

    /**
     * The money on its way back to the customer.
     *
     * @param payoutRef Stripe's transfer, null until there is one
     * @param failureReason null unless Stripe refused it
     */
    public record ReturnPayout(String payoutRef, String status, Money amount, String failureReason) {}

    public static CancellationReply of(CancelledBookingModel booking) {
        // Nothing pays it back yet, so there is no transfer to name
        ReturnPayout returnPayout = new ReturnPayout(null, "PENDING", new Money(booking.paidAmount(), booking.paidCurrency()), null);
        return new CancellationReply(booking.bookingRef().toString(), BookingStatus.CANCELLED.name(), booking.cancelledBy().partnerName(),
            booking.cancelledAt().toInstant().truncatedTo(ChronoUnit.MILLIS), booking.paymentReference(), booking.outcomeVersion(), returnPayout);
    }
}
