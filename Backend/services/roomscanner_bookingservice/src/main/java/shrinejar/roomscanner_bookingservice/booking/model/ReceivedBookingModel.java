package shrinejar.roomscanner_bookingservice.booking.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;

/** A booking for the receptionist's lists, with the status worked out for today. Amounts are in cents. */
public record ReceivedBookingModel(
    UUID bookingId,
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
    String paymentReference,
    StayStatus status,
    OffsetDateTime createdAt,
    OffsetDateTime decidedAt,
    OffsetDateTime archivedAt) {}
