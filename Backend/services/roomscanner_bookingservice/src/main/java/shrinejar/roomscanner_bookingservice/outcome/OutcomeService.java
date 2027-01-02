package shrinejar.roomscanner_bookingservice.outcome;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.outcome.dto.OutcomeRecordMessage;
import shrinejar.roomscanner_bookingservice.outcome.dto.PayoutOutcome;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.json.JsonMapper;

@Service
class OutcomeService implements OutcomeExternalApi {

    private final OutcomeRepository outcomeRepository;
    private final JsonMapper jsonMapper;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;
    private final Clock clock;

    OutcomeService(
        OutcomeRepository outcomeRepository,
        JsonMapper jsonMapper,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers,
        Clock clock
    ) {
        this.outcomeRepository = outcomeRepository;
        this.jsonMapper = jsonMapper;
        this.shardTransactionManagers = shardTransactionManagers;
        this.clock = clock;
    }

    @Override
    public void record(short shardId, BookingOutcome outcome) {
        String outcomeId = newOutcomeId(outcome.providerId());
        save(shardId, Topics.BOOKING_OUTCOMES, OutcomeRecordMessage.BOOKING_OPERATION, outcomeId, outcome.cpOrderId(),
            new OutcomeRecordMessage.BookingData(outcomeId, bookingRef(outcome.providerId(), outcome.bookingId()), outcome.cpOrderId(),
                outcome.version(), outcome.status().name(), outcome.cancelledBy(), outcome.rejectionReason(),
                outcome.paymentReference(), inMillis(outcome.occurredAt())));
    }

    @Override
    public void record(short shardId, PayoutOutcome outcome) {
        String outcomeId = newOutcomeId(outcome.providerId());
        save(shardId, Topics.PAYOUT_STATUS, OutcomeRecordMessage.PAYOUT_OPERATION, outcomeId, outcome.cpOrderId(),
            new OutcomeRecordMessage.PayoutData(outcomeId, bookingRef(outcome.providerId(), outcome.bookingId()), outcome.cpOrderId(),
                outcome.version(), outcome.paymentReference(), outcome.returnPayout(), inMillis(outcome.occurredAt())));
    }

    // CP's answer carries only this ID, so it has to lead back to the shard
    private static String newOutcomeId(UUID providerId) {
        return ShardedId.of(providerId, UUID.randomUUID()).toString();
    }

    private static String bookingRef(UUID providerId, UUID bookingId) {
        return bookingId == null ? null : ShardedId.of(providerId, bookingId).toString();
    }

    private static Instant inMillis(OffsetDateTime time) {
        return time.toInstant().truncatedTo(ChronoUnit.MILLIS);
    }

    private void save(short shardId, String topic, String operation, String outcomeId, String cpOrderId, Object data) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        String json = jsonMapper.writeValueAsString(new OutcomeRecordMessage("1.0", UUID.randomUUID().toString(), outcomeId, operation,
            "sea:pp", "sea:cp", now, data));

        // MANDATORY joins the caller's transaction and fails without one: a message saved on its own could tell CP
        // about a change that was rolled back
        TransactionTemplate callersTransaction = new TransactionTemplate(shardTransactionManagers.get(shardId));
        callersTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_MANDATORY);
        callersTransaction.executeWithoutResult(status ->
            outcomeRepository.insert(shardId, outcomeId, topic, cpOrderId, json, now));
    }
}
