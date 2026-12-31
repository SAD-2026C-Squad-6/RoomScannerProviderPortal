package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.dto.ReviewEligibility;
import shrinejar.roomscanner_bookingservice.booking.dto.ReviewEligibility.Reason;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequest;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequestHandler;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The review check on real bookings, from the request to a room that starts today. */
class ReviewEligibilityDatabaseTest extends DatabaseTest {

    @Autowired
    private List<PartnerRequestHandler> handlers;

    @Autowired
    private BookingInternalApi bookingInternalApi;

    @Autowired
    private ReceptionInternalApi receptionInternalApi;

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    @Autowired
    private JsonMapper jsonMapper;

    private BookingModel pay(UUID providerId, long paidTooMuch) {
        short shard = ShardRouter.getDestinationShard(providerId);
        UUID roomId = saveRoom(shard, providerId, 5, null);
        LocalDate today = LocalDate.now(ZoneId.of("Australia/Sydney"));   // where saveRoom puts its rooms
        QuoteModel quote = inventoryExternalApi.createQuote(shard, new StayRequest(providerId, roomId, today, today.plusDays(2), 1, 2, 0, false));
        return bookingInternalApi.create(shard, new BookingOrder(providerId, quote.quoteId(), "order-" + quote.quoteId(), "pi_" + quote.quoteId(),
            new Money(quote.totalAmount() + paidTooMuch, "USD"), "guest-1", "Lan Tran", OffsetDateTime.now()));
    }

    // As the listener does it: the reference alone leads to the shard
    private ReviewEligibility ask(ShardedId bookingRef, String customerId) {
        PartnerRequestHandler handler = handlers.stream().filter(found -> found.operation().equals("booking.eligibility.get")).findFirst().orElseThrow();
        JsonNode data = jsonMapper.createObjectNode().put("bookingRef", bookingRef.toString()).put("customerId", customerId);
        return (ReviewEligibility) handler.handle(handler.shardOf(data), new PartnerRequest("m-1", "c-1", null, data));
    }

    @ParameterizedTest
    @ValueSource(strings = {"9daf4ec4-f022-5c60-857c-7075316d9512", "7e9b81f4-2b89-4888-acc1-923a5d5261b2"})   // one per shard
    void aStayThatStartsTodayCanBeReviewedOnceItIsApproved(UUID providerId) {
        BookingModel booking = pay(providerId, 0);
        ShardedId bookingRef = ShardedId.of(providerId, booking.bookingId());
        assertThat(ask(bookingRef, "guest-1").reason()).isEqualTo(Reason.NOT_CONFIRMED);

        receptionInternalApi.approve(providerId, bookingRef);

        ReviewEligibility answer = ask(bookingRef, "guest-1");
        assertThat(answer.eligible()).isTrue();
        assertThat(answer.providerId()).isEqualTo(providerId);
        assertThat(answer.eligibleFrom()).isEqualTo(booking.checkIn());
        assertThat(answer.timeZone()).isEqualTo("Australia/Sydney");
        assertThat(ask(bookingRef, "guest-2").reason()).isEqualTo(Reason.NOT_OWNER);

        ShardedId rejected = ShardedId.of(providerId, pay(providerId, 1).bookingId());
        assertThatExceptionOfType(PartnerException.class).isThrownBy(() -> ask(rejected, "guest-1"))
            .satisfies(ex -> assertThat(ex.error().code()).isEqualTo("NOT_FOUND"));
    }
}
