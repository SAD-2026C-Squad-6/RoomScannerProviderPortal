package shrinejar.roomscanner_bookingservice.booking.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import shrinejar.roomscanner_bookingservice.booking.model.ReceivedBookingModel;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;

/**
 * Everything about one booking: the fields of its summary, and its price and payment.
 *
 * @param subtotal the price before the discount
 * @param discount null without a discount package
 * @param cancelReason null when none was given, or when it is not cancelled
 * @param decidedAt null while the booking is waiting
 */
public record BookingDetail(
    @JsonUnwrapped BookingSummary summary,
    Money nightlyRate,
    Money subtotal,
    Discount discount,
    String membershipTier,
    String cancelReason,
    Payment payment,
    OffsetDateTime decidedAt) {

    public record Discount(UUID packageId, String packageName, Money amount) {}

    /** The guest's payment on the Customer Portal. */
    public record Payment(String status, String reference, String failureReason) {}

    public static BookingDetail of(ReceivedBookingModel booking) {
        String currency = booking.currency();
        Discount discount = booking.packageId() == null ? null
            : new Discount(booking.packageId(), booking.packageName(), new Money(booking.discountAmount(), currency));
        // Nothing pays the provider or the guest yet, so an approved booking's payment is still held
        String paymentStatus = booking.status() == StayStatus.CANCELLED ? "REFUND_PENDING" : "HELD";
        return new BookingDetail(BookingSummary.of(booking), new Money(booking.nightlyRate(), currency),
            new Money(booking.totalAmount() + booking.discountAmount(), currency), discount,
            booking.premium() ? "PREMIUM" : "STANDARD", booking.cancelReason(),
            new Payment(paymentStatus, booking.paymentReference(), null), booking.decidedAt());
    }
}
