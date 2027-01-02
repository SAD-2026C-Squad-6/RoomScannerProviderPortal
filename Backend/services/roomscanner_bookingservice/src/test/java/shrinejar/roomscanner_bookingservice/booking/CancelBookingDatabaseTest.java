package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingDetail;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.RefusalException;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Cancelling a booking of a room that exists once, so its nights can only be sold again when they were freed. */
class CancelBookingDatabaseTest extends DatabaseTest {

    private static final short SHARD = 1;
    private static final UUID PROVIDER = PROVIDER_ON_SHARD_1;
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Australia/Sydney"));   // where saveRoom puts its rooms
    private static final LocalDate CHECK_IN = TODAY.plusDays(20);

    @Autowired
    private BookingInternalApi bookingInternalApi;

    @Autowired
    private ReceptionInternalApi receptionInternalApi;

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    @Autowired
    private JsonMapper jsonMapper;

    private UUID roomId;

    @BeforeEach
    void saveRoom() {
        roomId = saveRoom(SHARD, PROVIDER, 1, null);
    }

    private QuoteModel quote() {
        return inventoryExternalApi.createQuote(SHARD, new StayRequest(PROVIDER, roomId, CHECK_IN, CHECK_IN.plusDays(2), 1, 2, 0, false));
    }

    private BookingModel pay(QuoteModel quote) {
        return bookingInternalApi.create(SHARD, new BookingOrder(PROVIDER, quote.quoteId(), "order-" + quote.quoteId(), "pi_" + quote.quoteId(),
            new Money(quote.totalAmount(), "USD"), "guest-1", "Lan Tran", OffsetDateTime.now()));
    }

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("X-Provider-Id", PROVIDER));
    }

    private ResultActions approve(BookingModel booking) throws Exception {
        return call(post("/api/v1/bookings/{ref}/approve", ref(booking)));
    }

    private ResultActions cancel(BookingModel booking) throws Exception {
        return call(post("/api/v1/bookings/{ref}/cancel", ref(booking)));
    }

    private ResultActions cancel(BookingModel booking, String body) throws Exception {
        return call(post("/api/v1/bookings/{ref}/cancel", ref(booking)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String ref(BookingModel booking) {
        return ShardedId.of(PROVIDER, booking.bookingId()).toString();
    }

    private String savedStatus(BookingModel booking) {
        return db(SHARD).sql("SELECT status FROM booking WHERE booking_id = :id").param("id", booking.bookingId()).query(String.class).single();
    }

    private List<Integer> held() {
        return db(SHARD).sql("SELECT held FROM room_night WHERE room_id = :id").param("id", roomId).query(Integer.class).list();
    }

    private long readModelVersion() {
        return db(SHARD).sql("SELECT read_model_version FROM room WHERE room_id = :id").param("id", roomId).query(Long.class).single();
    }

    private long returns(BookingModel booking) {
        return db(SHARD).sql("SELECT count(*) FROM return_payout WHERE booking_id = :id").param("id", booking.bookingId()).query(Long.class).single();
    }

    private List<JsonNode> toldToCp(BookingModel booking) {
        return toldToCp(booking, Topics.BOOKING_OUTCOMES);
    }

    private List<JsonNode> toldToCp(BookingModel booking, String topic) {
        return db(SHARD).sql("SELECT message FROM outcome_message WHERE cp_order_id = :id AND topic = :topic ORDER BY created_at")
            .param("id", booking.cpOrderId()).param("topic", topic)
            .query(String.class).list().stream().map(message -> jsonMapper.readTree(message).get("data")).toList();
    }

    @Test
    void aWaitingRequestIsDeclinedWithAReason() throws Exception {
        BookingModel booking = pay(quote());

        cancel(booking, "{\"reason\": \" The room is being repaired. \"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookingRef").value(ref(booking)))
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.cancelledBy").value("PROVIDER"))
            .andExpect(jsonPath("$.cancelReason").value("The room is being repaired."))
            .andExpect(jsonPath("$.payment.status").value("REFUND_PENDING"))
            .andExpect(jsonPath("$.decidedAt").isNotEmpty());

        assertThat(held()).containsExactly(0, 0);
        assertThat(toldToCp(booking)).singleElement().satisfies(outcome -> {
            assertThat(outcome.get("bookingRef").asString()).isEqualTo(ref(booking));
            assertThat(outcome.get("bookingStatus").asString()).isEqualTo("CANCELLED");
            assertThat(outcome.get("cancelledBy").asString()).isEqualTo("RECEPTIONIST");
            assertThat(outcome.get("version").intValue()).isEqualTo(2);
        });
        assertThat(toldToCp(booking, Topics.PAYOUT_STATUS)).singleElement().satisfies(payout -> {
            assertThat(payout.get("bookingRef").asString()).isEqualTo(ref(booking));
            assertThat(payout.get("version").intValue()).isEqualTo(3);
            assertThat(payout.get("returnPayout")).isEqualTo(jsonMapper.readTree("""
                {"payoutRef": null, "status": "PENDING", "amount": {"amount": 20010, "currency": "USD"}, "failureReason": null}"""));
        });
        assertThat(returns(booking)).isEqualTo(1);
    }

    @Test
    void theNightsOfACancelledStayCanBeSoldAgain() throws Exception {
        BookingModel booking = pay(quote());
        approve(booking).andExpect(status().isOk());
        assertThatExceptionOfType(PartnerException.class).isThrownBy(this::quote);
        long soldOut = readModelVersion();

        cancel(booking).andExpect(status().isOk()).andExpect(jsonPath("$.cancelReason").isEmpty());

        assertThat(toldToCp(booking)).extracting(outcome -> outcome.get("version") + " " + outcome.get("bookingStatus").asString())
            .containsExactly("2 CONFIRMED", "3 CANCELLED");
        assertThat(readModelVersion()).as("the Catalogue has to see the free nights").isGreaterThan(soldOut);
        assertThat(savedStatus(pay(quote()))).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void aStayThatStartsTodayOrIsAlreadyCancelledIsLeftAsItIs() throws Exception {
        BookingModel booking = pay(quote());
        approve(booking);
        db(SHARD).sql("UPDATE booking SET check_in = :today WHERE booking_id = :id").param("today", TODAY).param("id", booking.bookingId()).update();

        cancel(booking).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("BOOKING_STATE_CHANGED"))
            .andExpect(jsonPath("$.current.bookingRef").value(ref(booking)))
            .andExpect(jsonPath("$.current.status").value("CONFIRMED"));
        assertThat(held()).containsExactly(1, 1);

        db(SHARD).sql("UPDATE booking SET check_in = :checkIn WHERE booking_id = :id").param("checkIn", CHECK_IN).param("id", booking.bookingId()).update();
        cancel(booking, "{\"reason\": \"First\"}").andExpect(status().isOk());
        cancel(booking, "{\"reason\": \"Second\"}").andExpect(status().isConflict())
            .andExpect(jsonPath("$.current.status").value("CANCELLED"))
            .andExpect(jsonPath("$.current.cancelReason").value("First"));
        assertThat(held()).as("freed once").containsExactly(0, 0);
        assertThat(toldToCp(booking)).hasSize(2);
        assertThat(toldToCp(booking, Topics.PAYOUT_STATUS)).as("paid back once").hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"reason\": \"%s\"}", "{\"reason\": "})
    void aReasonThatIsTooLongOrBrokenIsRefused(String body) throws Exception {
        BookingModel booking = pay(quote());

        cancel(booking, body.replace("%s", "a".repeat(501))).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        call(get("/api/v1/bookings/{ref}", ref(booking))).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    }

    @Test
    void ifCpCannotBeToldNothingIsCancelled() throws Exception {
        BookingModel booking = pay(quote());
        db(SHARD).sql("ALTER TABLE outcome_message RENAME TO outcome_message_hidden").update();
        try {
            cancel(booking).andExpect(status().is5xxServerError());
        } finally {
            db(SHARD).sql("ALTER TABLE outcome_message_hidden RENAME TO outcome_message").update();
        }

        assertThat(savedStatus(booking)).isEqualTo("PENDING_APPROVAL");
        assertThat(held()).containsExactly(1, 1);
        assertThat(returns(booking)).isZero();
    }

    // Starts the second while the first is not saved yet, and checks that it waits
    private <T> T atTheSameMoment(Runnable first, Callable<T> second) throws Exception {
        try (ExecutorService other = Executors.newSingleThreadExecutor()) {
            Future<T> answer = transaction(SHARD).execute(status -> {
                first.run();
                Future<T> waiting = other.submit(second);
                assertThatThrownBy(() -> waiting.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                return waiting;
            });
            return answer.get(10, TimeUnit.SECONDS);
        }
    }

    private static ShardedId bookingRef(BookingModel booking) {
        return ShardedId.of(PROVIDER, booking.bookingId());
    }

    @Test
    void aCancellationWaitsForAnApprovalAndThenCancelsTheConfirmedStay() throws Exception {
        BookingModel booking = pay(quote());

        BookingDetail answer = atTheSameMoment(
            () -> receptionInternalApi.approve(PROVIDER, bookingRef(booking)),
            () -> receptionInternalApi.cancel(PROVIDER, bookingRef(booking), null));

        assertThat(answer.summary().status()).isEqualTo(StayStatus.CANCELLED);
        assertThat(held()).containsExactly(0, 0);
        assertThat(toldToCp(booking)).extracting(outcome -> outcome.get("version").intValue()).containsExactly(2, 3);
    }

    @Test
    void anApprovalWaitsForACancellationAndIsThenRefused() throws Exception {
        BookingModel booking = pay(quote());

        Throwable refusal = atTheSameMoment(
            () -> receptionInternalApi.cancel(PROVIDER, bookingRef(booking), null),
            () -> catchThrowable(() -> receptionInternalApi.approve(PROVIDER, bookingRef(booking))));

        assertThat(refusal).isInstanceOfSatisfying(RefusalException.class,
            ex -> assertThat(ex.getCode()).isEqualTo("BOOKING_STATE_CHANGED"));
        assertThat(savedStatus(booking)).isEqualTo("CANCELLED");
        assertThat(toldToCp(booking)).hasSize(1);
    }

    @Test
    void ofSeveralReceptionistsCancellingAtOnceOneSucceedsAndTheRoomsAreFreedOnce() throws Exception {
        BookingModel booking = pay(quote());
        Callable<Integer> cancel = () -> cancel(booking).andReturn().getResponse().getStatus();

        try (ExecutorService receptionists = Executors.newFixedThreadPool(4)) {
            assertThat(receptionists.invokeAll(List.of(cancel, cancel, cancel, cancel)).stream().map(Future::resultNow))
                .containsExactlyInAnyOrder(200, 409, 409, 409);
        }
        assertThat(held()).containsExactly(0, 0);
        assertThat(toldToCp(booking)).hasSize(1);
    }

    @Test
    void anOrderForTheLastRoomWaitsForItsCancellationAndGetsTheRoom() throws Exception {
        QuoteModel nextGuest = quote();
        BookingModel booking = pay(quote());

        BookingModel next = atTheSameMoment(
            () -> receptionInternalApi.cancel(PROVIDER, bookingRef(booking), null),
            () -> pay(nextGuest));

        assertThat(next.rejectReason()).isNull();
        assertThat(held()).containsExactly(1, 1);
    }
}
