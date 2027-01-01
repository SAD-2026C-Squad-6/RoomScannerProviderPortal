package shrinejar.roomscanner_bookingservice.booking;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingCounts;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingFilter;
import shrinejar.roomscanner_bookingservice.booking.model.ReceivedBookingModel;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.paging.Cursor;

/** The bookings of one provider, as its receptionist sees them. Every query is limited to that provider. */
@Repository
class ReceptionRepository {

    // Starts every read, so the lists, the counts and one booking always agree on what is completed or left out
    private static final String RECEIVED_BOOKINGS = """
        WITH received_booking AS (
            SELECT b.booking_id, b.provider_id, b.room_id, b.branch_id, b.check_in, b.check_out, b.room_quantity,
                   b.adults, b.children, b.premium, b.nightly_rate, b.package_id, b.package_name, b.discount_amount, b.total_amount, b.currency,
                   b.guest_name, b.cp_order_id, b.payment_reference, b.created_at, b.decided_at, b.archived_at,
                   b.cancelled_by, b.cancel_reason, p.status AS payout_status, p.failure_reason AS payout_failure,
                   CASE WHEN b.status = 'CONFIRMED'
                             AND b.check_out < CAST(CAST(:now AS timestamptz) AT TIME ZONE r.time_zone AS date)
                        THEN 'COMPLETED' ELSE b.status END AS status
            FROM booking b
            JOIN room r ON r.room_id = b.room_id
            LEFT JOIN return_payout p ON p.booking_id = b.booking_id
            WHERE b.provider_id = :providerId AND b.status <> 'REJECTED'
        )
        """;

    private final Map<Short, JdbcClient> shardClients;

    ReceptionRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    /** @param after the last booking of the page before, or null for the first page */
    List<ReceivedBookingModel> list(
        short shardId, UUID providerId, OffsetDateTime now, BookingFilter filter, BookingSort sort, Cursor after, int rows) {

        return shardClients.get(shardId)
            .sql(RECEIVED_BOOKINGS + """
                SELECT * FROM received_booking
                WHERE (CAST(:status AS text) IS NULL OR status = :status)
                  AND (CAST(:archived AS boolean) IS NULL OR (archived_at IS NOT NULL) = :archived)
                  AND (CAST(:branchId AS uuid) IS NULL OR branch_id = :branchId)
                  AND (CAST(:roomId AS uuid) IS NULL OR room_id = :roomId)
                  AND (CAST(:from AS date) IS NULL OR check_out > :from)
                  AND (CAST(:to AS date) IS NULL OR check_in < :to)
                  -- Every word has to be in the guest's name or the reference
                  AND (CAST(:term AS text) IS NULL OR NOT EXISTS (
                      SELECT 1 FROM regexp_split_to_table(search_text(:term), ' ') word
                      WHERE strpos(search_text(guest_name || ' ' || booking_id), word) = 0))
                  AND (CAST(:afterId AS uuid) IS NULL OR %s)
                ORDER BY %s
                LIMIT :rows
                """.formatted(sort.afterCursor(), sort.orderBy()))
            .param("providerId", providerId)
            .param("now", now)
            .param("status", filter.status() == null ? null : filter.status().name())
            .param("archived", filter.archived())
            .param("branchId", filter.branchId())
            .param("roomId", filter.roomId())
            .param("from", filter.from())
            .param("to", filter.to())
            .param("term", withoutBucket(providerId, filter.term()))
            .param("afterValue", after == null ? null : sort.parse(after))
            .param("afterId", after == null ? null : after.id())
            .param("rows", rows)
            .query(ReceivedBookingModel.class)
            .list();
    }

    // All references of a provider start with its bucket, so that part tells no bookings apart
    private static String withoutBucket(UUID providerId, String term) {
        return term == null ? null : term.replaceAll("(?<!\\S)" + ShardRouter.getBucket(providerId) + "-", "");
    }

    BookingCounts count(short shardId, UUID providerId, OffsetDateTime now, UUID branchId) {
        return shardClients.get(shardId)
            .sql(RECEIVED_BOOKINGS + """
                SELECT count(*) FILTER (WHERE archived_at IS NULL AND status = 'PENDING_APPROVAL') AS pending_approval,
                       count(*) FILTER (WHERE archived_at IS NULL AND status = 'CONFIRMED')        AS confirmed,
                       count(*) FILTER (WHERE archived_at IS NULL AND status = 'COMPLETED')        AS completed,
                       count(*) FILTER (WHERE archived_at IS NULL AND status = 'CANCELLED')        AS cancelled,
                       count(*) FILTER (WHERE archived_at IS NOT NULL)                             AS archived
                FROM received_booking
                WHERE CAST(:branchId AS uuid) IS NULL OR branch_id = :branchId
                """)
            .param("providerId", providerId)
            .param("now", now)
            .param("branchId", branchId)
            .query(BookingCounts.class)
            .single();
    }

    Optional<ReceivedBookingModel> find(short shardId, UUID providerId, OffsetDateTime now, UUID bookingId) {
        return shardClients.get(shardId)
            .sql(RECEIVED_BOOKINGS + "SELECT * FROM received_booking WHERE booking_id = :bookingId")
            .param("providerId", providerId)
            .param("now", now)
            .param("bookingId", bookingId)
            .query(ReceivedBookingModel.class)
            .optional();
    }

    // Nobody else can change the booking until the caller's transaction ends. Read it after this, not before
    void lock(short shardId, UUID providerId, UUID bookingId) {
        shardClients.get(shardId)
            .sql("SELECT booking_id FROM booking WHERE booking_id = :bookingId AND provider_id = :providerId FOR UPDATE")
            .param("bookingId", bookingId)
            .param("providerId", providerId)
            .query(UUID.class)
            .optional();
    }

    /** Returns the outcome's version, for the message that tells the Customer Portal. */
    int confirm(short shardId, UUID bookingId, OffsetDateTime decidedAt) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE booking
                SET status = 'CONFIRMED', decided_at = :decidedAt, outcome_version = outcome_version + 1
                WHERE booking_id = :bookingId
                RETURNING outcome_version
                """)
            .param("decidedAt", decidedAt)
            .param("bookingId", bookingId)
            .query(Integer.class)
            .single();
    }

    /** @param archivedAt null puts the booking back in its list */
    void setArchivedAt(short shardId, UUID bookingId, OffsetDateTime archivedAt) {
        shardClients.get(shardId)
            .sql("UPDATE booking SET archived_at = CAST(:archivedAt AS timestamptz) WHERE booking_id = :bookingId")
            .param("archivedAt", archivedAt)
            .param("bookingId", bookingId)
            .update();
    }
}
