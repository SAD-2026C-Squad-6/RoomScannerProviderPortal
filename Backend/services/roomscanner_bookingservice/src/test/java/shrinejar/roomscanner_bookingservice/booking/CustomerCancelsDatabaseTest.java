package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingDetail;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.dto.CancellationReply;
import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequest;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.RefusalException;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.dto.ReturnPayout;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** booking.cancel on real bookings of a room that exists once. */
class CustomerCancelsDatabaseTest extends DatabaseTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Australia/Sydney"));   // where saveRoom puts its rooms

    @Autowired
    private CancellationHandler handler;

    @Autowired
    private BookingInternalApi bookingInternalApi;

    @Autowired
    private ReceptionInternalApi receptionInternalApi;

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    @Autowired
    private JsonMapper jsonMapper;

    private BookingModel pay(UUID providerId, LocalDate checkIn) {
        short shard = ShardRouter.getDestinationShard(providerId);
        UUID roomId = saveRoom(shard, providerId, 1, null);
        QuoteModel quote = inventoryExternalApi.createQuote(shard, new StayRequest(providerId, roomId, checkIn, checkIn.plusDays(2), 1, 2, 0, false));
        return bookingInternalApi.create(shard, new BookingOrder(providerId, quote.quoteId(), "order-" + quote.quoteId(), "pi_" + quote.quoteId(),
            new Money(quote.totalAmount(), "USD"), "guest-1", "Lan Tran", OffsetDateTime.now()));
    }

    private static ShardedId bookingRef(BookingModel booking) {
        return ShardedId.of(booking.providerId(), booking.bookingId());
    }

    // As the listener does it: the reference alone leads to the shard, and one transaction holds the work
    private CancellationReply cancel(BookingModel booking, String reason) {
        JsonNode data = jsonMapper.createObjectNode().put("bookingRef", bookingRef(booking).toString()).put("cpOrderId", booking.cpOrderId())
            .put("customerId", "guest-1").put("reason", reason);
        short shard = handler.shardOf(data);
        return transaction(shard).execute(status -> handler.handle(shard, new PartnerRequest("m-1", "c-1", null, data)));
    }

    private List<Integer> held(BookingModel booking) {
        return db(ShardRouter.getDestinationShard(booking.providerId())).sql("SELECT held FROM room_night WHERE room_id = :id")
            .param("id", booking.roomId()).query(Integer.class).list();
    }

    private long messagesToCp(BookingModel booking) {
        return db(ShardRouter.getDestinationShard(booking.providerId())).sql("SELECT count(*) FROM outcome_message WHERE cp_order_id = :id")
            .param("id", booking.cpOrderId()).query(Long.class).single();
    }

    private long returns(BookingModel booking) {
        return db(ShardRouter.getDestinationShard(booking.providerId())).sql("SELECT count(*) FROM return_payout WHERE booking_id = :id AND status = 'PENDING'")
            .param("id", booking.bookingId()).query(Long.class).single();
    }

    @ParameterizedTest
    @ValueSource(strings = {"9daf4ec4-f022-5c60-857c-7075316d9512", "7e9b81f4-2b89-4888-acc1-923a5d5261b2"})   // one per shard
    void aConfirmedStayIsCancelledAndTheReplySaysHowMuchGoesBack(UUID providerId) {
        BookingModel booking = pay(providerId, TODAY.plusDays(1));
        receptionInternalApi.approve(providerId, bookingRef(booking));

        CancellationReply reply = cancel(booking, "Flight cancelled");

        assertThat(reply.bookingRef()).isEqualTo(bookingRef(booking).toString());
        assertThat(reply.cancelledBy()).isEqualTo("CUSTOMER");
        assertThat(reply.cancelledAt()).isBetween(Instant.now().minusSeconds(60), Instant.now());
        assertThat(reply.originalPaymentRef()).isEqualTo(booking.paymentReference());
        assertThat(reply.version()).isEqualTo(3);
        assertThat(reply.returnPayout().amount()).isEqualTo(new Money(20_010, "USD"));
        assertThat(held(booking)).containsExactly(0, 0);
        assertThat(messagesToCp(booking)).as("only the approval").isEqualTo(1);
        assertThat(returns(booking)).isEqualTo(1);
        BookingDetail seenByReceptionist = receptionInternalApi.get(providerId, bookingRef(booking));
        assertThat(seenByReceptionist.summary().status()).isEqualTo(StayStatus.CANCELLED);
        assertThat(seenByReceptionist.summary().cancelledBy()).isEqualTo(CancelledBy.CUSTOMER);
        assertThat(seenByReceptionist.cancelReason()).isEqualTo("Flight cancelled");
    }

    @Test
    void cancellingAgainGetsTheSameAnswer() {
        BookingModel booking = pay(PROVIDER_ON_SHARD_1, TODAY.plusDays(1));

        CancellationReply first = cancel(booking, "Flight cancelled");

        assertThat(cancel(booking, "Changed my mind")).isEqualTo(first);
        assertThat(held(booking)).as("freed once").containsExactly(0, 0);
        assertThat(receptionInternalApi.get(PROVIDER_ON_SHARD_1, bookingRef(booking)).cancelReason()).isEqualTo("Flight cancelled");
    }

    @Test
    void aBookingTheReceptionistCancelledIsAnsweredAsTheirs() {
        BookingModel booking = pay(PROVIDER_ON_SHARD_1, TODAY.plusDays(1));
        receptionInternalApi.cancel(PROVIDER_ON_SHARD_1, bookingRef(booking), "The room is being repaired.");

        CancellationReply reply = cancel(booking, null);

        assertThat(reply.cancelledBy()).isEqualTo("RECEPTIONIST");
        assertThat(reply.version()).as("the last one CP was told, about the return").isEqualTo(3);
        assertThat(reply.returnPayout().amount()).isEqualTo(new Money(20_010, "USD"));
        assertThat(held(booking)).containsExactly(0, 0);
    }

    @Test
    void onTheFirstDayNothingIsCancelled() {
        BookingModel booking = pay(PROVIDER_ON_SHARD_1, TODAY);

        assertThatExceptionOfType(PartnerException.class).isThrownBy(() -> cancel(booking, null))
            .satisfies(ex -> assertThat(ex.error().code()).isEqualTo("CANCELLATION_CLOSED"));

        assertThat(receptionInternalApi.get(PROVIDER_ON_SHARD_1, bookingRef(booking)).summary().status()).isEqualTo(StayStatus.PENDING_APPROVAL);
        assertThat(held(booking)).containsExactly(1, 1);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"SUCCEEDED, tr_1, -, REFUNDED", "FAILED, -, payout_failed: account_invalid, REFUND_FAILED"})
    void bothSidesSeeWhatBecameOfTheMoney(PayoutStatus status, String payoutRef, String failureReason, String paymentStatus) {
        BookingModel booking = pay(PROVIDER_ON_SHARD_1, TODAY.plusDays(1));
        receptionInternalApi.cancel(PROVIDER_ON_SHARD_1, bookingRef(booking), null);
        db(1).sql("UPDATE return_payout SET status = :status, payout_ref = :ref, failure_reason = :reason, next_try_at = NULL WHERE booking_id = :id")
            .param("status", status.name()).param("ref", payoutRef).param("reason", failureReason).param("id", booking.bookingId()).update();

        assertThat(cancel(booking, null).returnPayout()).isEqualTo(new ReturnPayout(payoutRef, status, new Money(20_010, "USD"), failureReason));
        assertThat(receptionInternalApi.get(PROVIDER_ON_SHARD_1, bookingRef(booking)).payment())
            .isEqualTo(new BookingDetail.Payment(paymentStatus, booking.paymentReference(), failureReason));
    }

    // Starts the second while the first is not saved yet, and checks that it waits
    private <T> T atTheSameMoment(Runnable first, Callable<T> second) throws Exception {
        try (ExecutorService other = Executors.newSingleThreadExecutor()) {
            Future<T> answer = transaction(1).execute(status -> {
                first.run();
                Future<T> waiting = other.submit(second);
                assertThatThrownBy(() -> waiting.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                return waiting;
            });
            return answer.get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void ifTheReceptionistCancelsFirstTheCustomerGetsThatCancellation() throws Exception {
        BookingModel booking = pay(PROVIDER_ON_SHARD_1, TODAY.plusDays(1));

        CancellationReply reply = atTheSameMoment(
            () -> receptionInternalApi.cancel(PROVIDER_ON_SHARD_1, bookingRef(booking), null),
            () -> cancel(booking, null));

        assertThat(reply.cancelledBy()).isEqualTo("RECEPTIONIST");
        assertThat(reply.version()).isEqualTo(3);
        assertThat(held(booking)).as("freed once").containsExactly(0, 0);
        assertThat(messagesToCp(booking)).as("the cancellation and the return").isEqualTo(2);
        assertThat(returns(booking)).isEqualTo(1);
    }

    @Test
    void ifTheCustomerCancelsFirstTheReceptionistSeesIt() throws Exception {
        BookingModel booking = pay(PROVIDER_ON_SHARD_1, TODAY.plusDays(1));

        Throwable refusal = atTheSameMoment(
            () -> cancel(booking, null),
            () -> catchThrowable(() -> receptionInternalApi.cancel(PROVIDER_ON_SHARD_1, bookingRef(booking), null)));

        assertThat(refusal).isInstanceOfSatisfying(RefusalException.class, ex -> assertThat(ex.getCurrent())
            .isInstanceOfSatisfying(BookingDetail.class, current -> assertThat(current.summary().cancelledBy()).isEqualTo(CancelledBy.CUSTOMER)));
        assertThat(held(booking)).as("freed once").containsExactly(0, 0);
        assertThat(messagesToCp(booking)).isZero();
        assertThat(returns(booking)).isEqualTo(1);
    }
}
