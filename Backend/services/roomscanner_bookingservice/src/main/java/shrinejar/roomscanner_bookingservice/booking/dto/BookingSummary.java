package shrinejar.roomscanner_bookingservice.booking.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.booking.model.ReceivedBookingModel;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;

/**
 * One booking in a list, with the field names the website reads.
 *
 * @param roomName null, like roomType and branchName: room.created does not send them yet
 * @param checkOut the morning the guest leaves
 * @param cancelledBy null unless it is cancelled
 */
public record BookingSummary(
    String bookingRef,
    StayStatus status,
    String guestName,
    UUID roomId,
    String roomName,
    String roomType,
    UUID branchId,
    String branchName,
    LocalDate checkIn,
    LocalDate checkOut,
    long nights,
    int adults,
    int children,
    int roomQuantity,
    Money total,
    OffsetDateTime receivedAt,
    OffsetDateTime archivedAt,
    CancelledBy cancelledBy) {

    public static BookingSummary of(ReceivedBookingModel booking) {
        return new BookingSummary(booking.bookingRef().toString(), booking.status(), booking.guestName(), booking.roomId(),
            null, null, booking.branchId(), null, booking.checkIn(), booking.checkOut(),
            ChronoUnit.DAYS.between(booking.checkIn(), booking.checkOut()), booking.adults(), booking.children(),
            booking.roomQuantity(), new Money(booking.totalAmount(), booking.currency()), booking.createdAt(),
            booking.archivedAt(), booking.cancelledBy());
    }
}
