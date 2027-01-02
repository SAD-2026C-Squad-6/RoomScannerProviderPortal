package shrinejar.roomscanner_bookingservice.booking;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.SimplePropertySqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.booking.model.CancelledBookingModel;
import shrinejar.roomscanner_bookingservice.booking.model.ReviewedStay;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;

@Repository
class BookingRepository {

    private final Map<Short, JdbcClient> shardClients;

    BookingRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    void insert(short shardId, BookingModel booking) {
        SimplePropertySqlParameterSource params = new SimplePropertySqlParameterSource(booking);
        // The driver does not take an enum unless it is told to send its name
        params.registerSqlType("status", Types.VARCHAR);
        params.registerSqlType("rejectReason", Types.VARCHAR);
        shardClients.get(shardId)
            .sql("""
                INSERT INTO booking (booking_id, provider_id, room_id, branch_id, quote_id, check_in, check_out,
                                     room_quantity, adults, children, premium, nightly_rate, package_id, package_name,
                                     discount_amount, total_amount, currency, guest_id, guest_name, cp_order_id,
                                     payment_reference, paid_amount, paid_currency, status, reject_reason)
                VALUES (:bookingId, :providerId, :roomId, :branchId, :quoteId, :checkIn, :checkOut,
                        :roomQuantity, :adults, :children, :premium, :nightlyRate, :packageId, :packageName,
                        :discountAmount, :totalAmount, :currency, :guestId, :guestName, :cpOrderId,
                        :paymentReference, :paidAmount, :paidCurrency, :status, :rejectReason)
                """)
            .paramSource(params)
            .update();
    }

    Optional<BookingModel> find(short shardId, UUID bookingId) {
        return shardClients.get(shardId)
            .sql("SELECT * FROM booking WHERE booking_id = :bookingId")
            .param("bookingId", bookingId)
            .query(BookingModel.class)
            .optional();
    }

    /** The booking as it is now. No one else can change it until the caller's transaction ends. */
    BookingModel lock(short shardId, UUID bookingId) {
        return shardClients.get(shardId)
            .sql("SELECT * FROM booking WHERE booking_id = :bookingId FOR UPDATE")
            .param("bookingId", bookingId)
            .query(BookingModel.class)
            .single();
    }

    Optional<BookingModel> findByCpOrderId(short shardId, String cpOrderId) {
        return shardClients.get(shardId)
            .sql("SELECT * FROM booking WHERE cp_order_id = :cpOrderId")
            .param("cpOrderId", cpOrderId)
            .query(BookingModel.class)
            .optional();
    }

    Optional<BookingModel> findByPaymentReference(short shardId, UUID providerId, String paymentReference) {
        return shardClients.get(shardId)
            .sql("SELECT * FROM booking WHERE provider_id = :providerId AND payment_reference = :paymentReference")
            .param("providerId", providerId)
            .param("paymentReference", paymentReference)
            .query(BookingModel.class)
            .optional();
    }

    /** The room's requests that nobody has answered yet. No one else can answer them until the caller's transaction ends. */
    List<BookingModel> lockWaiting(short shardId, UUID roomId) {
        return shardClients.get(shardId)
            .sql("SELECT * FROM booking WHERE room_id = :roomId AND status = 'PENDING_APPROVAL' ORDER BY booking_id FOR UPDATE")
            .param("roomId", roomId)
            .query(BookingModel.class)
            .list();
    }

    /** Returns the outcome's version, for the message that tells the Customer Portal. */
    int cancel(short shardId, UUID bookingId, CancelledBy cancelledBy, String reason, OffsetDateTime decidedAt) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE booking
                SET status = 'CANCELLED', cancelled_by = :cancelledBy, cancel_reason = :reason, decided_at = :decidedAt,
                    outcome_version = outcome_version + 1
                WHERE booking_id = :bookingId
                RETURNING outcome_version
                """)
            .param("cancelledBy", cancelledBy.name())
            .param("reason", reason)
            .param("decidedAt", decidedAt)
            .param("bookingId", bookingId)
            .query(Integer.class)
            .single();
    }

    CancelledBookingModel findCancelled(short shardId, UUID bookingId) {
        return shardClients.get(shardId)
            .sql("""
                SELECT b.booking_id, b.provider_id, b.cancelled_by, b.decided_at AS cancelled_at, b.payment_reference, b.paid_amount,
                       b.paid_currency, COALESCE(p.status, 'PENDING') AS payout_status, p.payout_ref,
                       p.failure_reason AS payout_failure, b.outcome_version
                FROM booking b
                LEFT JOIN return_payout p ON p.booking_id = b.booking_id
                WHERE b.booking_id = :bookingId AND b.status = 'CANCELLED'
                """)
            .param("bookingId", bookingId)
            .query(CancelledBookingModel.class)
            .single();
    }

    // A rejected order leaves its quote free, so the guest can still pay it correctly
    boolean isQuoteBooked(short shardId, UUID quoteId) {
        return shardClients.get(shardId)
            .sql("SELECT EXISTS (SELECT 1 FROM booking WHERE quote_id = :quoteId AND status <> 'REJECTED')")
            .param("quoteId", quoteId)
            .query(Boolean.class)
            .single();
    }

    // CP never got a reference for a rejected order, so for CP there is no such booking
    Optional<ReviewedStay> findReviewedStay(short shardId, UUID bookingId) {
        return shardClients.get(shardId)
            .sql("""
                SELECT b.provider_id, b.guest_id, b.status, b.check_in, r.time_zone
                FROM booking b
                JOIN room r ON r.room_id = b.room_id
                WHERE b.booking_id = :bookingId AND b.status <> 'REJECTED'
                """)
            .param("bookingId", bookingId)
            .query(ReviewedStay.class)
            .optional();
    }
}
