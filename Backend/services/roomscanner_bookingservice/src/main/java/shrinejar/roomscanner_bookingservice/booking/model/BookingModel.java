package shrinejar.roomscanner_bookingservice.booking.model;

import java.time.LocalDate;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.RejectReason;

/**
 * A guest's paid stay. The price is the quote's, so later changes of the room or its package do not touch it. Amounts
 * are in cents; the package is null without a discount, rejectReason unless the status is REJECTED.
 */
public record BookingModel(
    UUID bookingId,
    UUID providerId,
    UUID roomId,
    UUID branchId,
    UUID quoteId,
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
    String guestId,
    String guestName,
    String cpOrderId,
    String paymentReference,
    long paidAmount,
    String paidCurrency,
    BookingStatus status,
    RejectReason rejectReason) {}
