package shrinejar.roomscanner_bookingservice.payout;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import shrinejar.roomscanner_bookingservice.payout.model.DuePayout;
import shrinejar.roomscanner_bookingservice.payout.model.TransferResult;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;

/** The returns in a real database: whose turn it is, and when the next try is. */
class PayoutDatabaseTest extends DatabaseTest {

    private static final short SHARD = 0;
    private static final Instant START = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @Autowired
    private PayoutRepository payoutRepository;

    @Autowired
    private PayoutService payoutService;

    @BeforeEach
    void noneOfAnotherTest() {
        db(SHARD).sql("DELETE FROM return_payout").update();
    }

    private UUID saveBooking(String status, long paidAmount) {
        UUID bookingId = UUID.randomUUID();
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_0, 1, null);
        db(SHARD).sql("""
                WITH stay AS (
                    INSERT INTO quote (quote_id, provider_id, room_id, check_in, check_out, room_quantity, adults, children, premium,
                                       nightly_rate, discount_amount, total_amount, currency, expires_at)
                    VALUES (:id, :providerId, :roomId, '2027-05-01', '2027-05-03', 1, 2, 0, false, 10005, 0, 20010, 'USD', now())
                    RETURNING quote_id)
                INSERT INTO booking (booking_id, provider_id, room_id, branch_id, quote_id, check_in, check_out, room_quantity, adults,
                                     children, premium, nightly_rate, discount_amount, total_amount, currency, guest_id, guest_name,
                                     cp_order_id, payment_reference, paid_amount, paid_currency, status, reject_reason)
                SELECT :id, :providerId, :roomId, gen_random_uuid(), quote_id, '2027-05-01', '2027-05-03', 1, 2, 0, false, 10005, 0, 20010,
                       'USD', 'guest-1', 'Lan Tran', 'order-' || :id, 'pi_' || :id, :paidAmount, 'USD', :status,
                       CASE WHEN :status = 'REJECTED' THEN 'SOLD_OUT' END
                FROM stay
                """)
            .param("id", bookingId).param("providerId", PROVIDER_ON_SHARD_0).param("roomId", roomId)
            .param("paidAmount", paidAmount).param("status", status).update();
        return bookingId;
    }

    private UUID savePayout(Instant firstTryAt) {
        UUID bookingId = saveBooking("CANCELLED", 20_010);
        assertThat(payoutRepository.insert(SHARD, bookingId, firstTryAt)).isTrue();
        return bookingId;
    }

    @Test
    void itTakesTheWholePaymentOfTheBookingThatWaitedLongest() {
        savePayout(START);
        UUID longest = savePayout(START.minusSeconds(5));

        assertThat(payoutRepository.takeDue(SHARD, START)).contains(new DuePayout(longest, PROVIDER_ON_SHARD_0,
            BookingStatus.CANCELLED, "order-" + longest, "guest-1", "pi_" + longest, 20_010, "USD", 0));
    }

    @Test
    void withoutAnAnswerTheWaitsGrowFrom30SecondsTo10Minutes() {
        savePayout(START);
        List<Long> waits = new ArrayList<>();
        Instant triedAt = START;
        for (int tries = 0; tries < 8; tries++) {
            assertThat(payoutRepository.takeDue(SHARD, triedAt)).isPresent();
            Instant nextTryAt = db(SHARD).sql("SELECT next_try_at FROM return_payout").query(OffsetDateTime.class).single().toInstant();
            assertThat(payoutRepository.takeDue(SHARD, nextTryAt.minusMillis(1))).as("not before it is due").isEmpty();
            waits.add(Duration.between(triedAt, nextTryAt).toSeconds());
            triedAt = nextTryAt;
        }

        assertThat(waits).containsExactly(30L, 30L, 60L, 120L, 240L, 480L, 600L, 600L);
    }

    @Test
    void itCountsTheDaysSinceTheFirstTry() {
        savePayout(START);
        payoutRepository.takeDue(SHARD, START);

        assertThat(payoutRepository.takeDue(SHARD, START.plus(Duration.ofHours(24)).minusSeconds(1)).orElseThrow().daysTried()).isZero();
        assertThat(payoutRepository.takeDue(SHARD, START.plus(Duration.ofHours(25))).orElseThrow().daysTried()).isEqualTo(1);
        assertThat(payoutRepository.takeDue(SHARD, START.plus(Duration.ofHours(49))).orElseThrow().daysTried()).isEqualTo(2);
    }

    @Test
    void twoCopiesOfBookingNeverTakeTheSameOne() throws Exception {
        for (int i = 0; i < 20; i++) {
            savePayout(START);
        }
        List<UUID> taken = new ArrayList<>();
        try (ExecutorService copies = Executors.newFixedThreadPool(2)) {
            List<Future<List<UUID>>> both = new ArrayList<>();
            for (int copy = 0; copy < 2; copy++) {
                both.add(copies.submit(() -> {
                    List<UUID> mine = new ArrayList<>();
                    for (Optional<DuePayout> due = payoutRepository.takeDue(SHARD, START); due.isPresent(); due = payoutRepository.takeDue(SHARD, START)) {
                        mine.add(due.get().bookingId());
                    }
                    return mine;
                }));
            }
            for (Future<List<UUID>> copy : both) {
                taken.addAll(copy.get());
            }
        }

        assertThat(taken).hasSize(20).doesNotHaveDuplicates();
    }

    @Test
    void oneThatIsSettledIsNeverTakenOrChangedAgain() {
        UUID bookingId = savePayout(START);

        assertThat(payoutRepository.settle(SHARD, bookingId, PayoutStatus.SUCCEEDED, "tr_1", null)).isTrue();

        assertThat(payoutRepository.takeDue(SHARD, START.plus(Duration.ofDays(30)))).isEmpty();
        assertThat(payoutRepository.settle(SHARD, bookingId, PayoutStatus.FAILED, null, "too late")).isFalse();
    }

    private List<String> toldToCp(UUID bookingId) {
        return db(SHARD).sql("""
                SELECT concat_ws(' ', data->>'version', data->'returnPayout'->>'status', data->'returnPayout'->>'payoutRef', data->'returnPayout'->>'failureReason')
                FROM (SELECT CAST(message AS json)->'data' AS data FROM outcome_message WHERE cp_order_id = 'order-' || :id AND topic = 'payout.status') told
                ORDER BY CAST(data->>'version' AS integer)
                """).param("id", bookingId).query(String.class).list();
    }

    @Test
    void whatStripeAnsweredIsToldToCpOnceWithTheNextVersion() {
        UUID sent = saveBooking("CANCELLED", 20_010);
        UUID refused = saveBooking("CANCELLED", 20_010);

        transaction(SHARD).executeWithoutResult(status -> {
            payoutService.giveBackAndTell(SHARD, sent);
            payoutService.giveBackAndTell(SHARD, refused);
        });
        transaction(SHARD).executeWithoutResult(status -> {
            assertThat(payoutService.settle(SHARD, sent, TransferResult.sent("tr_1"))).isTrue();
            assertThat(payoutService.settle(SHARD, sent, TransferResult.sent("tr_1"))).isFalse();
            assertThat(payoutService.settle(SHARD, refused, TransferResult.refused("account_invalid"))).isTrue();
        });

        assertThat(toldToCp(sent)).containsExactly("2 PENDING", "3 SUCCEEDED tr_1");
        assertThat(toldToCp(refused)).containsExactly("2 PENDING", "3 FAILED payout_failed: account_invalid");
    }

    @Test
    void aGuestWhoPaidNothingGetsNothingBack() {
        assertThat(payoutRepository.insert(SHARD, saveBooking("REJECTED", 0), START)).isFalse();
    }

    @Test
    void aRefusedOrderHasNoBookingRef() {
        payoutRepository.insert(SHARD, saveBooking("REJECTED", 15_000), START);

        assertThat(payoutRepository.takeDue(SHARD, START)).hasValueSatisfying(due -> {
            assertThat(due.bookingRef()).isNull();
            assertThat(due.paidAmount()).as("what was paid, not the price").isEqualTo(15_000);
        });
    }
}
