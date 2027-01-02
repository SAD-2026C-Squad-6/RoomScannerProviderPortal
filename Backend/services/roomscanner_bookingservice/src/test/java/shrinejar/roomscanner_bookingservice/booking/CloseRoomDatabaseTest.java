package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.enums.RejectReason;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import shrinejar.roomscanner_bookingservice.shared.kafka.ShardMessageHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What happens to a room's bookings when the Catalogue archives it. */
class CloseRoomDatabaseTest extends DatabaseTest {

    private static final short SHARD = 1;
    private static final UUID PROVIDER = PROVIDER_ON_SHARD_1;
    private static final LocalDate CHECK_IN = LocalDate.now().plusDays(20);

    @Autowired
    private List<ShardMessageHandler> shardMessageHandlers;

    @Autowired
    private BookingInternalApi bookingInternalApi;

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    @Autowired
    private JsonMapper jsonMapper;

    private final UUID requestId = UUID.randomUUID();
    private UUID roomId;

    @BeforeEach
    void saveRoom() {
        roomId = saveRoom(SHARD, PROVIDER, 5, null);
    }

    // As it comes from the shard's own topic
    private void close() {
        shardMessageHandlers.stream().filter(handler -> handler.sourceTopic().equals(Topics.ROOM_EVENTS)).findFirst().orElseThrow()
            .handle(SHARD, """
                {"type": "room.archive-requested", "roomId": "%s", "providerId": "%s", "requestId": "%s"}""".formatted(roomId, PROVIDER, requestId));
    }

    private QuoteModel quote(int rooms) {
        return inventoryExternalApi.createQuote(SHARD, new StayRequest(PROVIDER, roomId, CHECK_IN, CHECK_IN.plusDays(2), rooms, rooms, 0, false));
    }

    private BookingModel pay(QuoteModel quote) {
        return bookingInternalApi.create(SHARD, new BookingOrder(PROVIDER, quote.quoteId(), "order-" + quote.quoteId(), "pi_" + quote.quoteId(),
            new Money(quote.totalAmount(), "USD"), "guest-1", "Lan Tran", OffsetDateTime.now()));
    }

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("X-Provider-Id", PROVIDER));
    }

    private static String ref(BookingModel booking) {
        return ShardedId.of(PROVIDER, booking.bookingId()).toString();
    }

    private String savedStatus(BookingModel booking) {
        return db(SHARD).sql("SELECT status FROM booking WHERE booking_id = :id").param("id", booking.bookingId()).query(String.class).single();
    }

    private String roomStatus() {
        return db(SHARD).sql("SELECT status FROM room WHERE room_id = :id").param("id", roomId).query(String.class).single();
    }

    private int held() {
        return db(SHARD).sql("SELECT max(held) FROM room_night WHERE room_id = :id").param("id", roomId).query(Integer.class).single();
    }

    private List<JsonNode> toldToCp(BookingModel booking) {
        return toldToCp(booking, Topics.BOOKING_OUTCOMES);
    }

    private List<JsonNode> toldToCp(BookingModel booking, String topic) {
        return db(SHARD).sql("SELECT message FROM outcome_message WHERE cp_order_id = :id AND topic = :topic ORDER BY created_at")
            .param("id", booking.cpOrderId()).param("topic", topic)
            .query(String.class).list().stream().map(message -> jsonMapper.readTree(message).get("data")).toList();
    }

    private List<JsonNode> answers() {
        return db(SHARD).sql("SELECT payload FROM outbox_event WHERE topic = :topic AND event_key = :roomId ORDER BY sequence_no")
            .param("topic", Topics.ROOM_CLOSED).param("roomId", roomId.toString())
            .query(String.class).list().stream().map(jsonMapper::readTree).toList();
    }

    @Test
    void waitingRequestsAreDeclinedAndConfirmedStaysAreKept() throws Exception {
        BookingModel waiting = pay(quote(1));
        BookingModel waitingForTwo = pay(quote(2));
        BookingModel confirmed = pay(quote(1));
        call(post("/api/v1/bookings/{ref}/approve", ref(confirmed))).andExpect(status().isOk());

        close();

        for (BookingModel declined : List.of(waiting, waitingForTwo)) {
            call(get("/api/v1/bookings/{ref}", ref(declined)))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledBy").value("SYSTEM"))
                .andExpect(jsonPath("$.cancelReason").value("The room was archived before this request was answered."))
                .andExpect(jsonPath("$.payment.status").value("REFUND_PENDING"))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty());
            assertThat(toldToCp(declined)).singleElement().satisfies(outcome -> {
                assertThat(outcome.get("bookingRef").asString()).isEqualTo(ref(declined));
                assertThat(outcome.get("bookingStatus").asString()).isEqualTo("CANCELLED");
                assertThat(outcome.get("cancelledBy").asString()).isEqualTo("RECEPTIONIST");
                assertThat(outcome.get("version").intValue()).isEqualTo(2);
                assertThat(outcome.get("rejectionReason").isNull()).isTrue();
            });
            assertThat(toldToCp(declined, Topics.PAYOUT_STATUS)).singleElement().satisfies(payout -> {
                assertThat(payout.get("version").intValue()).isEqualTo(3);
                assertThat(payout.get("returnPayout").get("status").asString()).isEqualTo("PENDING");
                assertThat(payout.get("returnPayout").get("amount").get("amount").longValue()).isEqualTo(declined.paidAmount());
            });
        }
        call(get("/api/v1/bookings/{ref}", ref(confirmed)))
            .andExpect(jsonPath("$.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.cancelledBy").isEmpty())
            .andExpect(jsonPath("$.cancelReason").isEmpty());
        assertThat(toldToCp(confirmed)).extracting(outcome -> outcome.get("bookingStatus").asString()).containsExactly("CONFIRMED");
        assertThat(held()).as("only the confirmed stay").isEqualTo(1);
        assertThat(answers()).singleElement().satisfies(answer ->
            assertThat(answer.get("requestId").asString()).isEqualTo(requestId.toString()));
    }

    @Test
    void aRepeatedRequestChangesNothingAndGetsTheSameAnswer() {
        BookingModel waiting = pay(quote(1));
        close();

        close();

        assertThat(answers()).hasSize(2);
        assertThat(answers().get(1)).isEqualTo(answers().get(0));
        assertThat(toldToCp(waiting)).hasSize(1);
        assertThat(held()).isZero();
    }

    @Test
    void afterThatTheRoomCannotBeBookedAndADeclinedRequestNotApproved() throws Exception {
        QuoteModel earlierQuote = quote(1);
        BookingModel waiting = pay(quote(1));
        close();

        assertThatExceptionOfType(PartnerException.class).isThrownBy(() -> quote(1));
        assertThat(pay(earlierQuote).rejectReason()).isEqualTo(RejectReason.OFF_SALE);
        call(post("/api/v1/bookings/{ref}/approve", ref(waiting)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOOKING_STATE_CHANGED"))
            .andExpect(jsonPath("$.current.status").value("CANCELLED"));
    }

    @Test
    void ifCpCannotBeToldNothingIsClosed() {
        BookingModel waiting = pay(quote(1));
        db(SHARD).sql("ALTER TABLE outcome_message RENAME TO outcome_message_hidden").update();
        try {
            assertThatThrownBy(this::close).isInstanceOf(RuntimeException.class);
        } finally {
            db(SHARD).sql("ALTER TABLE outcome_message_hidden RENAME TO outcome_message").update();
        }

        assertThat(roomStatus()).isEqualTo("ON_SALE");
        assertThat(savedStatus(waiting)).isEqualTo("PENDING_APPROVAL");
        assertThat(held()).isEqualTo(1);
        assertThat(answers()).isEmpty();
    }

    @Test
    void anApprovalAtTheSameMomentIsWaitedForAndKept() throws Exception {
        BookingModel booking = pay(quote(1));

        CompletableFuture<Void> closing = transaction(SHARD).execute(status -> {
            db(SHARD).sql("UPDATE booking SET status = 'CONFIRMED' WHERE booking_id = :id").param("id", booking.bookingId()).update();
            CompletableFuture<Void> other = CompletableFuture.runAsync(this::close);
            assertThatThrownBy(() -> other.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(java.util.concurrent.TimeoutException.class);
            return other;
        });
        closing.get(10, TimeUnit.SECONDS);

        assertThat(roomStatus()).isEqualTo("CLOSED");
        assertThat(savedStatus(booking)).isEqualTo("CONFIRMED");
        assertThat(held()).isEqualTo(1);
    }

    @Test
    void aRoomThatWasNeverSavedIsAnsweredToo() {
        roomId = UUID.randomUUID();

        close();

        assertThat(answers()).hasSize(1);
    }
}
