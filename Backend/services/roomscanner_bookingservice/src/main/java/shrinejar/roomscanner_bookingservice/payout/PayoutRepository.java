package shrinejar.roomscanner_bookingservice.payout;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.payout.model.DuePayout;
import shrinejar.roomscanner_bookingservice.payout.model.PaidOrder;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;

/** The guests' money that goes back. How much, and for which order, is read from the booking. */
@Repository
class PayoutRepository {

    private final Map<Short, JdbcClient> shardClients;

    PayoutRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    Set<Short> getShardIds() {
        return shardClients.keySet();
    }

    /** Returns false when the guest paid nothing, so there is nothing to send back. */
    boolean insert(short shardId, UUID bookingId, Instant firstTryAt) {
        return shardClients.get(shardId)
            .sql("""
                INSERT INTO return_payout (booking_id, next_try_at)
                SELECT booking_id, :firstTryAt FROM booking WHERE booking_id = :bookingId AND paid_amount > 0
                """)
            .param("firstTryAt", utc(firstTryAt))
            .param("bookingId", bookingId)
            .update() == 1;
    }

    /**
     * Takes the payout that has waited longest and plans its next try, in case this one brings no answer: as long after
     * it as the tries have gone on so far, between 30 seconds and 10 minutes. Until then no copy of Booking takes it
     * again, so 30 seconds has to be longer than Stripe is given to answer.
     */
    Optional<DuePayout> takeDue(short shardId, Instant now) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE return_payout p
                SET first_tried_at = COALESCE(p.first_tried_at, CAST(:now AS timestamptz)),
                    -- Both leave out a NULL, so the first wait is 30 seconds
                    next_try_at = CAST(:now AS timestamptz)
                        + LEAST(GREATEST(CAST(:now AS timestamptz) - p.first_tried_at, INTERVAL '30 seconds'), INTERVAL '10 minutes')
                FROM booking b
                WHERE b.booking_id = p.booking_id
                  AND p.booking_id = (SELECT booking_id FROM return_payout WHERE next_try_at <= CAST(:now AS timestamptz)
                                      ORDER BY next_try_at LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING b.booking_id, b.provider_id, b.status AS booking_status, b.cp_order_id, b.guest_id,
                          b.payment_reference, b.paid_amount, b.paid_currency,
                          CAST(floor(extract(epoch FROM CAST(:now AS timestamptz) - p.first_tried_at) / 86400) AS integer) AS days_tried
                """)
            .param("now", utc(now))
            .query(DuePayout.class)
            .optional();
    }

    /** Returns false when it was already settled. */
    boolean settle(short shardId, UUID bookingId, PayoutStatus status, String payoutRef, String failureReason) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE return_payout
                SET status = :status, payout_ref = :payoutRef, failure_reason = :failureReason, next_try_at = NULL
                WHERE booking_id = :bookingId AND status = 'PENDING'
                """)
            .param("status", status.name())
            .param("payoutRef", payoutRef)
            .param("failureReason", failureReason)
            .param("bookingId", bookingId)
            .update() == 1;
    }

    /** Counts one more message to the Customer Portal about this order, and returns what that message says of it. */
    PaidOrder takeNextVersion(short shardId, UUID bookingId) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE booking SET outcome_version = outcome_version + 1
                WHERE booking_id = :bookingId
                RETURNING provider_id, status, cp_order_id, payment_reference, paid_amount, paid_currency, outcome_version
                """)
            .param("bookingId", bookingId)
            .query(PaidOrder.class)
            .single();
    }

    // The driver takes no Instant
    private static OffsetDateTime utc(Instant time) {
        return time.atOffset(ZoneOffset.UTC);
    }
}
