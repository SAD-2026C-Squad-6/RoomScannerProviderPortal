package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;

/** The receptionist's endpoints on bookings made from paid orders. Each test has a provider of its own. */
class ReceptionDatabaseTest extends DatabaseTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Australia/Sydney"));   // where saveRoom puts its rooms

    @Autowired
    private BookingInternalApi bookingInternalApi;

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    private final UUID providerId = UUID.randomUUID();
    private final short shard = ShardRouter.getDestinationShard(providerId);

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("X-Provider-Id", providerId));
    }

    private ResultActions list(String query) throws Exception {
        return call(get("/api/v1/bookings" + query));
    }

    private UUID saveRoom() {
        return saveRoom(shard, providerId, 50, null);
    }

    // A waiting booking of 2 adults for 2 nights
    private UUID book(UUID roomId, String guestName, LocalDate checkIn) {
        QuoteModel quote = inventoryExternalApi.createQuote(shard,
            new StayRequest(providerId, roomId, checkIn, checkIn.plusDays(2), 1, 2, 0, false));
        return bookingInternalApi.create(shard, new BookingOrder(providerId, quote.quoteId(), "order-" + quote.quoteId(),
            "pi_" + quote.quoteId(), new Money(quote.totalAmount(), "USD"), "guest-1", guestName, OffsetDateTime.now())).bookingId();
    }

    private UUID book(UUID roomId, String guestName) {
        return book(roomId, guestName, TODAY.plusDays(20));
    }

    // As the website and CP get it
    private String ref(UUID bookingId) {
        return ShardedId.of(providerId, bookingId).toString();
    }

    private void change(UUID bookingId, String assignments) {
        assertThat(db(shard).sql("UPDATE booking SET " + assignments + " WHERE booking_id = :bookingId")
            .param("bookingId", bookingId).update()).isEqualTo(1);
    }

    private void confirmStay(UUID bookingId, LocalDate checkIn, LocalDate checkOut) {
        change(bookingId, "status = 'CONFIRMED', check_in = '" + checkIn + "', check_out = '" + checkOut + "'");
    }

    @Test
    void aBookingIsShownWithItsPriceAndPayment() throws Exception {
        UUID packageId = UUID.randomUUID();
        db(shard).sql("INSERT INTO discount_package (package_id, provider_id, name, percent_off) VALUES (:id, :providerId, 'Winter Saver', 10)")
            .param("id", packageId).param("providerId", providerId).update();
        UUID roomId = saveRoom(shard, providerId, 5, packageId);
        QuoteModel quote = inventoryExternalApi.createQuote(shard,
            new StayRequest(providerId, roomId, TODAY.plusDays(3), TODAY.plusDays(6), 2, 3, 1, true));
        UUID bookingId = bookingInternalApi.create(shard, new BookingOrder(providerId, quote.quoteId(), "order-detail", "pi_detail",
            new Money(quote.totalAmount(), "USD"), "guest-1", "Lan Tran", OffsetDateTime.now())).bookingId();

        call(get("/api/v1/bookings/{ref}", ref(bookingId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookingRef").value(ref(bookingId)))
            .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
            .andExpect(jsonPath("$.guestName").value("Lan Tran"))
            .andExpect(jsonPath("$.roomId").value(roomId.toString()))
            .andExpect(jsonPath("$.checkIn").value(TODAY.plusDays(3).toString()))
            .andExpect(jsonPath("$.checkOut").value(TODAY.plusDays(6).toString()))
            .andExpect(jsonPath("$.nights").value(3))
            .andExpect(jsonPath("$.adults").value(3))
            .andExpect(jsonPath("$.children").value(1))
            .andExpect(jsonPath("$.roomQuantity").value(2))
            .andExpect(jsonPath("$.nightlyRate.amount").value(10_005))
            .andExpect(jsonPath("$.subtotal.amount").value(60_030))
            .andExpect(jsonPath("$.discount.packageId").value(packageId.toString()))
            .andExpect(jsonPath("$.discount.packageName").value("Winter Saver"))
            .andExpect(jsonPath("$.discount.amount.amount").value(6_003))
            .andExpect(jsonPath("$.total.amount").value(54_027))
            .andExpect(jsonPath("$.total.currency").value("USD"))
            .andExpect(jsonPath("$.membershipTier").value("PREMIUM"))
            .andExpect(jsonPath("$.payment.status").value("HELD"))
            .andExpect(jsonPath("$.payment.reference").value("pi_detail"))
            .andExpect(jsonPath("$.receivedAt").isNotEmpty())
            .andExpect(jsonPath("$.decidedAt").isEmpty())
            .andExpect(jsonPath("$.archivedAt").isEmpty())
            .andExpect(jsonPath("$.summary").doesNotExist());
    }

    @Test
    void eachListHasItsOwnBookingsInItsOwnOrder() throws Exception {
        UUID roomId = saveRoom();
        UUID waitingOld = book(roomId, "Waiting Old");
        UUID waitingNew = book(roomId, "Waiting New");
        change(waitingOld, "created_at = now() - interval '2 days'");
        UUID later = book(roomId, "Later");
        UUID sooner = book(roomId, "Sooner");
        confirmStay(later, TODAY.plusDays(9), TODAY.plusDays(10));
        confirmStay(sooner, TODAY.plusDays(1), TODAY.plusDays(2));
        UUID longAgo = book(roomId, "Long Ago");
        UUID recent = book(roomId, "Recent");
        confirmStay(longAgo, TODAY.minusDays(30), TODAY.minusDays(28));
        confirmStay(recent, TODAY.minusDays(5), TODAY.minusDays(3));
        UUID cancelled = book(roomId, "Cancelled");
        change(cancelled, "status = 'CANCELLED'");
        UUID archivedFirst = book(roomId, "Archived First");
        UUID archivedLast = book(roomId, "Archived Last");
        change(archivedFirst, "status = 'CANCELLED', archived_at = now() - interval '1 hour'");
        change(archivedLast, "status = 'CANCELLED', archived_at = now()");
        UUID rejected = book(roomId, "Rejected");
        change(rejected, "status = 'REJECTED', reject_reason = 'SOLD_OUT'");

        list("?status=PENDING_APPROVAL").andExpect(jsonPath("$.items[*].bookingRef", contains(ref(waitingNew), ref(waitingOld))))
            .andExpect(jsonPath("$.nextCursor").isEmpty());
        list("?status=CONFIRMED").andExpect(jsonPath("$.items[*].bookingRef", contains(ref(sooner), ref(later))));
        list("?status=COMPLETED").andExpect(jsonPath("$.items[*].bookingRef", contains(ref(recent), ref(longAgo))))
            .andExpect(jsonPath("$.items[0].status").value("COMPLETED"));
        list("?status=CANCELLED").andExpect(jsonPath("$.items[*].bookingRef", contains(ref(cancelled))));
        list("?archived=true").andExpect(jsonPath("$.items[*].bookingRef", contains(ref(archivedLast), ref(archivedFirst))));
        list("").andExpect(jsonPath("$.items", hasSize(7)));
        call(get("/api/v1/bookings/counts")).andExpect(status().isOk())
            .andExpect(jsonPath("$.pendingApproval").value(2))
            .andExpect(jsonPath("$.confirmed").value(2))
            .andExpect(jsonPath("$.completed").value(2))
            .andExpect(jsonPath("$.cancelled").value(1))
            .andExpect(jsonPath("$.archived").value(2));
        call(get("/api/v1/bookings/{ref}", ref(rejected))).andExpect(status().isNotFound());
        // One room's history has the archived bookings too, the latest stay first
        call(get("/api/v1/rooms/{roomId}/bookings", roomId)).andExpect(jsonPath("$.items", hasSize(9)))
            .andExpect(jsonPath("$.items[8].bookingRef").value(ref(longAgo)));
        call(get("/api/v1/rooms/{roomId}/bookings", saveRoom())).andExpect(jsonPath("$.items", hasSize(0)));
    }

    // It is never the same date in both places
    @Test
    void aStayIsCompletedTheDayAfterCheckOutInTheRoomsTimeZone() throws Exception {
        LocalDate yesterdayInKiritimati = LocalDate.now(ZoneId.of("Pacific/Kiritimati")).minusDays(1);
        List<String> statuses = new ArrayList<>();
        for (String timeZone : List.of("Pacific/Kiritimati", "Pacific/Pago_Pago")) {
            UUID roomId = saveRoom();
            db(shard).sql("UPDATE room SET time_zone = :timeZone WHERE room_id = :roomId")
                .param("timeZone", timeZone).param("roomId", roomId).update();
            UUID bookingId = book(roomId, "Lan Tran");
            confirmStay(bookingId, yesterdayInKiritimati.minusDays(1), yesterdayInKiritimati);
            statuses.add(JsonPath.read(call(get("/api/v1/bookings/{ref}", ref(bookingId))).andReturn().getResponse().getContentAsString(), "$.status"));
        }
        assertThat(statuses).containsExactly("COMPLETED", "CONFIRMED");

        UUID leavingToday = book(saveRoom(), "Leaving Today");
        confirmStay(leavingToday, TODAY.minusDays(2), TODAY);
        call(get("/api/v1/bookings/{ref}", ref(leavingToday))).andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?status=PENDING_APPROVAL", "?status=CONFIRMED", "?archived=true"})
    void pagesFollowEachOtherWithoutSkippingOrRepeating(String query) throws Exception {
        UUID roomId = saveRoom();
        List<String> booked = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            UUID bookingId = book(roomId, "Guest " + i);
            // All with the same time and stay, so only the ID tells them apart
            change(bookingId, "created_at = '2026-12-01T10:00:00.123456Z'");
            if (query.contains("CONFIRMED")) {
                change(bookingId, "status = 'CONFIRMED'");
            } else if (query.contains("archived")) {
                change(bookingId, "status = 'CANCELLED', archived_at = '2026-12-02T10:00:00.123456Z'");
            }
            booked.add(ref(bookingId));
        }

        List<String> read = new ArrayList<>();
        String cursor = null;
        do {
            String body = list(query + "&limit=2" + (cursor == null ? "" : "&cursor=" + cursor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            read.addAll(JsonPath.<List<String>>read(body, "$.items[*].bookingRef"));
            cursor = JsonPath.read(body, "$.nextCursor");
        } while (cursor != null && read.size() < 20);

        assertThat(read).hasSize(5).containsExactlyInAnyOrderElementsOf(booked);
    }

    @ParameterizedTest
    @CsvSource({
        "nguyen, 1", "Đào, 1", "dao thi, 1", "NGUYỄN  đào, 1", "tran, 1", "nguyen tran, 0", "%, 2", "o'brien, 0"
    })
    void searchIgnoresCaseAndAccentsAndNeedsEveryWord(String term, int found) throws Exception {
        UUID roomId = saveRoom();
        book(roomId, "Nguyễn Thị Đào");
        book(roomId, "Lan Trần");

        call(get("/api/v1/bookings").param("q", term)).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(found)));
    }

    @Test
    void bookingsAreFilteredByReferenceBranchAndDates() throws Exception {
        UUID roomId = saveRoom();
        UUID bookingId = book(roomId, "Lan Tran", TODAY.plusDays(10));   // nights of day 10 and 11
        book(saveRoom(), "Other Branch", TODAY.plusDays(30));
        String branchId = db(shard).sql("SELECT branch_id FROM room WHERE room_id = :roomId").param("roomId", roomId)
            .query(UUID.class).single().toString();

        list("?q=" + bookingId).andExpect(jsonPath("$.items", hasSize(1)));
        list("?q=tran " + ref(bookingId).substring(0, 12)).andExpect(jsonPath("$.items", hasSize(1)));
        list("?q=" + ref(bookingId)).andExpect(jsonPath("$.items[*].bookingRef", contains(ref(bookingId))));
        list("?branchId=" + branchId).andExpect(jsonPath("$.items[*].bookingRef", contains(ref(bookingId))));
        call(get("/api/v1/bookings/counts").param("branchId", branchId)).andExpect(jsonPath("$.pendingApproval").value(1));
        list("?from=" + TODAY.plusDays(11) + "&to=" + TODAY.plusDays(20)).andExpect(jsonPath("$.items", hasSize(1)));
        list("?from=" + TODAY.plusDays(12) + "&to=" + TODAY.plusDays(20)).andExpect(jsonPath("$.items", hasSize(0)));
        list("?from=" + TODAY + "&to=" + TODAY.plusDays(10)).andExpect(jsonPath("$.items", hasSize(0)));
        list("?from=" + TODAY + "&to=" + TODAY.plusDays(11)).andExpect(jsonPath("$.items", hasSize(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "?status=REJECTED", "?status=waiting", "?limit=0", "?limit=51", "?limit=x", "?cursor=nonsense", "?from=1/2/2027", "?branchId=1",
        "?cursor=MjAyNy0wMS0wMXw5ZGFmNGVjNC1mMDIyLTVjNjAtODU3Yy03MDc1MzE2ZDk1MTI&status=PENDING_APPROVAL"   // of a list sorted by date
    })
    void aWrongFilterIsRefused(String query) throws Exception {
        list(query).andExpect(status().isBadRequest());
    }

    @Test
    void approvingConfirmsTheBookingAndKeepsItsRooms() throws Exception {
        UUID roomId = saveRoom();
        UUID bookingId = book(roomId, "Lan Tran");

        call(post("/api/v1/bookings/{ref}/approve", ref(bookingId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.decidedAt").isNotEmpty());

        call(get("/api/v1/bookings/{ref}", ref(bookingId))).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(db(shard).sql("SELECT held FROM room_night WHERE room_id = :roomId").param("roomId", roomId)
            .query(Integer.class).list()).containsExactly(1, 1);
        // The website shows "current" when somebody else answered first
        call(post("/api/v1/bookings/{ref}/approve", ref(bookingId)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("BOOKING_STATE_CHANGED"))
            .andExpect(jsonPath("$.current.bookingRef").value(ref(bookingId)))
            .andExpect(jsonPath("$.current.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.current.payment.status").value("HELD"));
    }

    @Test
    void ofSeveralReceptionistsApprovingAtOnceOneSucceeds() throws Exception {
        UUID bookingId = book(saveRoom(), "Lan Tran");
        Callable<Integer> approve = () -> call(post("/api/v1/bookings/{ref}/approve", ref(bookingId))).andReturn().getResponse().getStatus();

        try (ExecutorService receptionists = Executors.newFixedThreadPool(4)) {
            List<Integer> answers = receptionists.invokeAll(List.of(approve, approve, approve, approve)).stream().map(Future::resultNow).toList();
            assertThat(answers).containsExactlyInAnyOrder(200, 409, 409, 409);
        }
    }

    @Test
    void anArchivedBookingLeavesItsListAndComesBack() throws Exception {
        UUID bookingId = book(saveRoom(), "Lan Tran");
        confirmStay(bookingId, TODAY.minusDays(5), TODAY.minusDays(3));

        String archived = call(post("/api/v1/bookings/{ref}/archive", ref(bookingId))).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("COMPLETED"))
            .andExpect(jsonPath("$.archivedAt").isNotEmpty()).andReturn().getResponse().getContentAsString();
        String again = call(post("/api/v1/bookings/{ref}/archive", ref(bookingId))).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        assertThat(again).isEqualTo(archived);
        list("?status=COMPLETED").andExpect(jsonPath("$.items", hasSize(0)));
        list("?archived=true").andExpect(jsonPath("$.items", hasSize(1)));

        for (int i = 0; i < 2; i++) {
            call(post("/api/v1/bookings/{ref}/unarchive", ref(bookingId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.archivedAt").isEmpty());
        }
        list("?status=COMPLETED").andExpect(jsonPath("$.items", hasSize(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING_APPROVAL", "CONFIRMED"})
    void aBookingThatStillNeedsAttentionCannotBeArchived(String status) throws Exception {
        UUID bookingId = book(saveRoom(), "Lan Tran");
        change(bookingId, "status = '" + status + "'");

        call(post("/api/v1/bookings/{ref}/archive", ref(bookingId))).andExpect(status().isConflict())
            .andExpect(jsonPath("$.current.status").value(status))
            .andExpect(jsonPath("$.current.archivedAt").isEmpty());
    }

    @Test
    void anotherProvidersBookingIsNotFoundAndNotChanged() throws Exception {
        UUID roomId = saveRoom();
        UUID bookingId = book(roomId, "Lan Tran");
        // On the same shard, so only the provider's ID keeps them apart
        UUID stranger = UUID.randomUUID();
        while (ShardRouter.getDestinationShard(stranger) != shard) {
            stranger = UUID.randomUUID();
        }

        // Even with the stranger's own bucket in front
        ShardedId strangersRef = ShardedId.of(stranger, bookingId);
        mvc.perform(get("/api/v1/bookings/{ref}", strangersRef).header("X-Provider-Id", stranger))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        for (String action : List.of("approve", "cancel", "archive", "unarchive")) {
            mvc.perform(post("/api/v1/bookings/{ref}/" + action, strangersRef).header("X-Provider-Id", stranger)).andExpect(status().isNotFound());
        }
        mvc.perform(get("/api/v1/rooms/{roomId}/bookings", roomId).header("X-Provider-Id", stranger)).andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/v1/bookings").header("X-Provider-Id", stranger)).andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/v1/bookings")).andExpect(status().isBadRequest());
        call(get("/api/v1/bookings/{ref}", ref(bookingId))).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
        call(get("/api/v1/bookings/{ref}", ref(UUID.randomUUID()))).andExpect(status().isNotFound());
    }

    @Test
    void onlyTheExactReferenceFindsABooking() throws Exception {
        UUID bookingId = book(saveRoom(), "Lan Tran");
        int otherBucket = (ShardRouter.getBucket(providerId) + 1) % 64;

        call(get("/api/v1/bookings/{ref}", otherBucket + "-" + bookingId)).andExpect(status().isNotFound());
        for (String wrong : List.of(bookingId.toString(), "64-" + bookingId, "17", "17-abc")) {
            call(post("/api/v1/bookings/{ref}/approve", wrong)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        call(get("/api/v1/bookings/{ref}", ref(bookingId))).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    }

    @Test
    void approvingSavesOneMessageForCpAndOnlyIfTheApprovalIsSaved() throws Exception {
        UUID bookingId = book(saveRoom(), "Lan Tran");
        String cpOrderId = db(shard).sql("SELECT cp_order_id FROM booking WHERE booking_id = :id").param("id", bookingId)
            .query(String.class).single();
        String messages = "SELECT message FROM outcome_message WHERE cp_order_id = :cpOrderId";

        // The message cannot be saved, so the booking has to stay as it was
        db(shard).sql("ALTER TABLE outcome_message RENAME TO outcome_message_hidden").update();
        try {
            call(post("/api/v1/bookings/{ref}/approve", ref(bookingId))).andExpect(status().is5xxServerError());
        } finally {
            db(shard).sql("ALTER TABLE outcome_message_hidden RENAME TO outcome_message").update();
        }
        call(get("/api/v1/bookings/{ref}", ref(bookingId))).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
        assertThat(db(shard).sql(messages).param("cpOrderId", cpOrderId).query(String.class).list()).isEmpty();

        call(post("/api/v1/bookings/{ref}/approve", ref(bookingId))).andExpect(status().isOk());
        call(post("/api/v1/bookings/{ref}/approve", ref(bookingId))).andExpect(status().isConflict());

        assertThat(db(shard).sql(messages).param("cpOrderId", cpOrderId).query(String.class).list()).singleElement()
            .satisfies(message -> assertThat(JsonPath.<Integer>read(message, "$.data.version")).isEqualTo(2));
    }
}
