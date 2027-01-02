package shrinejar.roomscanner_bookingservice.outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;

import com.jayway.jsonpath.JsonPath;

import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.outcome.dto.PayoutOutcome;
import shrinejar.roomscanner_bookingservice.outcome.model.OutcomeMessage;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.dto.ReturnPayout;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The messages waiting for CP's confirmation, in a real database. */
class OutcomeDatabaseTest extends DatabaseTest {

    private static final short SHARD = 0;

    @Autowired
    private OutcomeExternalApi outcomeExternalApi;

    @Autowired
    private OutcomeRepository outcomeRepository;

    @Autowired
    private JsonMapper jsonMapper;

    private final String cpOrderId = UUID.randomUUID().toString();

    private void record(BookingOutcome outcome) {
        transaction(SHARD).executeWithoutResult(status -> outcomeExternalApi.record(SHARD, outcome));
    }

    private BookingOutcome rejected() {
        return new BookingOutcome(PROVIDER_ON_SHARD_0, null, cpOrderId, 1, BookingStatus.REJECTED, null, "QUOTE_EXPIRED", "pi_1", OffsetDateTime.now());
    }

    // The messages of this test that are to be sent by then
    private List<OutcomeMessage> dueAt(Instant time) {
        return outcomeRepository.findDue(SHARD, time, 1000).stream().filter(message -> message.cpOrderId().equals(cpOrderId)).toList();
    }

    @Test
    void aRejectedOrderHasNoBookingRefButEveryFieldIsThere() {
        record(rejected());

        assertThat(dueAt(Instant.now())).singleElement().satisfies(message -> {
            assertThat(message.topic()).isEqualTo("booking.outcome");
            assertThat(message.outcomeId()).startsWith("3-");   // the provider's bucket
            assertThat(message.message()).contains("\"bookingRef\":null", "\"cancelledBy\":null");
            assertThat(JsonPath.<String>read(message.message(), "$.data.rejectionReason")).isEqualTo("QUOTE_EXPIRED");
        });
    }

    // The contract's example, with the longer reference this service gives out
    @Test
    void aReturnIsToldAsTheContractHasIt() {
        UUID bookingId = UUID.randomUUID();
        transaction(SHARD).executeWithoutResult(status -> outcomeExternalApi.record(SHARD, new PayoutOutcome(PROVIDER_ON_SHARD_0, bookingId, cpOrderId, 4,
            "pi_01HQd90X", new ReturnPayout(null, PayoutStatus.PENDING, new Money(12_600, "USD"), null), OffsetDateTime.parse("2027-03-20T09:10:05.000123+07:00"))));

        OutcomeMessage saved = dueAt(Instant.now()).getFirst();
        assertThat(saved.topic()).isEqualTo("payout.status");
        JsonNode message = jsonMapper.readTree(saved.message());
        assertThat(message.get("operation").asString()).isEqualTo("payout.status.record");
        assertThat(message.get("correlationId").asString()).isEqualTo(saved.outcomeId());
        assertThat(message.get("data")).isEqualTo(jsonMapper.readTree("""
            {"outcomeId": "%s", "bookingRef": "3-%s", "cpOrderId": "%s", "version": 4, "originalPaymentRef": "pi_01HQd90X",
             "returnPayout": {"payoutRef": null, "status": "PENDING", "amount": {"amount": 12600, "currency": "USD"}, "failureReason": null},
             "occurredAt": "2027-03-20T02:10:05Z"}
            """.formatted(saved.outcomeId(), bookingId, cpOrderId)));
    }

    @Test
    void itIsOnlySavedTogetherWithTheChangeItTellsAbout() {
        assertThatExceptionOfType(IllegalTransactionStateException.class).isThrownBy(() -> outcomeExternalApi.record(SHARD, rejected()));

        transaction(SHARD).executeWithoutResult(status -> {
            outcomeExternalApi.record(SHARD, rejected());
            status.setRollbackOnly();
        });
        assertThat(dueAt(Instant.now())).isEmpty();
    }

    @Test
    void aMessageConfirmedWhileItWasSentAgainStaysStopped() {
        record(rejected());
        String outcomeId = dueAt(Instant.now()).getFirst().outcomeId();
        Instant nextWeek = Instant.now().plusSeconds(7 * 24 * 3600);

        outcomeRepository.markSent(SHARD, outcomeId, Instant.now().plusSeconds(60));
        assertThat(dueAt(Instant.now())).isEmpty();
        assertThat(dueAt(nextWeek)).singleElement().satisfies(message -> assertThat(message.timesSent()).isEqualTo(1));

        assertThat(outcomeRepository.confirm(SHARD, outcomeId, Instant.now())).isTrue();
        outcomeRepository.markSent(SHARD, outcomeId, Instant.now());

        assertThat(dueAt(nextWeek)).isEmpty();
        assertThat(outcomeRepository.stop(SHARD, outcomeId, "too late")).isFalse();
        assertThat(outcomeRepository.confirm(SHARD, outcomeId, Instant.now())).isFalse();
    }
}
