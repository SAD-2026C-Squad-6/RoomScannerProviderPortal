package shrinejar.roomscanner_bookingservice.booking.dto;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import shrinejar.roomscanner_bookingservice.booking.model.CancelledBookingModel;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.dto.ReturnPayout;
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

    public static CancellationReply of(CancelledBookingModel booking) {
        ReturnPayout returnPayout = new ReturnPayout(booking.payoutRef(), booking.payoutStatus(),
            new Money(booking.paidAmount(), booking.paidCurrency()), booking.payoutFailure());
        return new CancellationReply(booking.bookingRef().toString(), BookingStatus.CANCELLED.name(), booking.cancelledBy().partnerName(),
            booking.cancelledAt().toInstant().truncatedTo(ChronoUnit.MILLIS), booking.paymentReference(), booking.outcomeVersion(), returnPayout);
    }
}
