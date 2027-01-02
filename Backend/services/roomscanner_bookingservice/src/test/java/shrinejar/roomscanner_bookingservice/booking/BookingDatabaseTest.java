package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.RejectReason;

/** Paid orders in a real database: from a quote to a booking that holds its rooms. */
class BookingDatabaseTest extends DatabaseTest {

    private static final short SHARD = 0;
    private static final LocalDate CHECK_IN = LocalDate.now().plusDays(20);

    @Autowired
    private BookingInternalApi bookingInternalApi;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    private QuoteModel quote(UUID roomId) {
        return inventoryExternalApi.createQuote(SHARD,
            new StayRequest(PROVIDER_ON_SHARD_0, roomId, CHECK_IN, CHECK_IN.plusDays(2), 1, 2, 0, false));
    }

    private static BookingOrder order(QuoteModel quote, String paymentReference) {
        return new BookingOrder(PROVIDER_ON_SHARD_0, quote.quoteId(), "order_" + paymentReference,
            paymentReference, new Money(quote.totalAmount(), "USD"), "guest-1", "Lan Tran", OffsetDateTime.now());
    }

    private List<Integer> held(UUID roomId) {
        return db(SHARD).sql("SELECT held FROM room_night WHERE room_id = :roomId ORDER BY night").param("roomId", roomId)
            .query(Integer.class).list();
    }

    // Several guests' orders at the same moment
    private static List<BookingModel> atOnce(List<Callable<BookingModel>> orders) throws Exception {
        try (ExecutorService guests = Executors.newFixedThreadPool(orders.size())) {
            return guests.invokeAll(orders).stream().map(Future::resultNow).toList();
        }
    }

    @Test
    void aPaidOrderIsSavedWithItsPriceAndHoldsEveryNight() {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_0, 2, null);
        QuoteModel quote = quote(roomId);

        BookingModel booking = bookingInternalApi.create(SHARD, order(quote, "pi_" + roomId));

        assertThat(booking.status()).isEqualTo(BookingStatus.PENDING_APPROVAL);
        assertThat(booking.totalAmount()).isEqualTo(20_010);
        assertThat(held(roomId)).containsExactly(1, 1);
        assertThat(bookingRepository.findByPaymentReference(SHARD, PROVIDER_ON_SHARD_0, "pi_" + roomId)).contains(booking);
        assertThat(bookingRepository.findByPaymentReference(SHARD, UUID.randomUUID(), "pi_" + roomId)).isEmpty();
    }

    @Test
    void theSameOrderSentManyTimesAtOnceIsOneBooking() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_0, 5, null);
        BookingOrder order = order(quote(roomId), "pi_" + roomId);
        Callable<BookingModel> send = () -> bookingInternalApi.create(SHARD, order);

        List<BookingModel> bookings = atOnce(List.of(send, send, send, send));

        assertThat(bookings.stream().map(BookingModel::bookingId).distinct()).hasSize(1);
        assertThat(held(roomId)).containsExactly(1, 1);
    }

    @Test
    void ofTwoPaidGuestsForTheLastRoomOneIsBookedAndTheOtherIsKeptToBePaidBack() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_0, 1, null);
        BookingOrder first = order(quote(roomId), "pi_1_" + roomId);
        BookingOrder second = order(quote(roomId), "pi_2_" + roomId);

        List<BookingModel> bookings = atOnce(List.of(
            () -> bookingInternalApi.create(SHARD, first), () -> bookingInternalApi.create(SHARD, second)));

        assertThat(bookings).extracting(BookingModel::status)
            .containsExactlyInAnyOrder(BookingStatus.PENDING_APPROVAL, BookingStatus.REJECTED);
        assertThat(bookings).filteredOn(booking -> booking.status() == BookingStatus.REJECTED).singleElement()
            .satisfies(booking -> {
                assertThat(booking.rejectReason()).isEqualTo(RejectReason.SOLD_OUT);
                assertThat(bookingRepository.findByPaymentReference(SHARD, PROVIDER_ON_SHARD_0, booking.paymentReference()))
                    .contains(booking);
            });
        assertThat(held(roomId)).containsExactly(1, 1);
    }

    private List<String> toldToCp(String cpOrderId) {
        return db(SHARD).sql("""
                SELECT concat_ws(' ', data->>'version', topic, data->>'bookingRef', data->>'bookingStatus', data->>'rejectionReason',
                                 data->'returnPayout'->>'status', data->'returnPayout'->'amount'->>'amount')
                FROM (SELECT topic, CAST(message AS json)->'data' AS data FROM outcome_message WHERE cp_order_id = :id) told
                ORDER BY CAST(data->>'version' AS integer)
                """).param("id", cpOrderId).query(String.class).list();
    }

    @Test
    void whatTheGuestPaidForARejectedOrderGoesBackOnceAndCpIsToldBoth() {
        QuoteModel quote = quote(saveRoom(SHARD, PROVIDER_ON_SHARD_0, 1, null));
        BookingOrder tooLittle = new BookingOrder(PROVIDER_ON_SHARD_0, quote.quoteId(), "order_" + quote.quoteId(), "pi_" + quote.quoteId(),
            new Money(15_000, "USD"), "guest-1", "Lan Tran", OffsetDateTime.now());

        BookingModel booking = bookingInternalApi.create(SHARD, tooLittle);
        assertThat(bookingInternalApi.create(SHARD, tooLittle)).isEqualTo(booking);

        assertThat(toldToCp(tooLittle.cpOrderId())).containsExactly(
            "1 booking.outcome REJECTED AMOUNT_MISMATCH", "2 payout.status PENDING 15000");
        assertThat(db(SHARD).sql("SELECT status FROM return_payout WHERE booking_id = :id").param("id", booking.bookingId())
            .query(String.class).list()).containsExactly("PENDING");
    }

    @Test
    void aBookedOrderKeepsItsMoneyAndNothingElseIsToldToCp() {
        QuoteModel quote = quote(saveRoom(SHARD, PROVIDER_ON_SHARD_0, 1, null));

        BookingModel booking = bookingInternalApi.create(SHARD, order(quote, "pi_" + quote.quoteId()));

        assertThat(toldToCp(booking.cpOrderId())).isEmpty();
        assertThat(db(SHARD).sql("SELECT count(*) FROM return_payout WHERE booking_id = :id").param("id", booking.bookingId())
            .query(Long.class).single()).isZero();
    }

    @Test
    void aQuoteIsBookedOnceButAWrongPaymentDoesNotUseItUp() {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_0, 5, null);
        QuoteModel quote = quote(roomId);
        BookingOrder wrongAmount = new BookingOrder(PROVIDER_ON_SHARD_0, quote.quoteId(), "order_low_" + roomId,
            "pi_low_" + roomId, new Money(1, "USD"), "guest-1", "Lan Tran", OffsetDateTime.now());

        assertThat(bookingInternalApi.create(SHARD, wrongAmount).rejectReason()).isEqualTo(RejectReason.WRONG_AMOUNT);
        assertThat(bookingInternalApi.create(SHARD, order(quote, "pi_a_" + roomId)).status()).isEqualTo(BookingStatus.PENDING_APPROVAL);
        assertThat(bookingInternalApi.create(SHARD, order(quote, "pi_b_" + roomId)).rejectReason()).isEqualTo(RejectReason.QUOTE_USED);
        assertThat(held(roomId)).containsExactly(1, 1);
    }
}
