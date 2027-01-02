package shrinejar.roomscanner_bookingservice.outcome;

import java.time.Clock;
import java.time.Instant;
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
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        // CP's answer carries only this ID, so it has to lead back to the shard
        String outcomeId = ShardedId.of(outcome.providerId(), UUID.randomUUID()).toString();
        String bookingRef = outcome.bookingId() == null ? null
            : ShardedId.of(outcome.providerId(), outcome.bookingId()).toString();
        OutcomeRecordMessage message = new OutcomeRecordMessage("1.0", UUID.randomUUID().toString(), outcomeId,
            OutcomeRecordMessage.OPERATION, "sea:pp", "sea:cp", now,
            new OutcomeRecordMessage.Data(outcomeId, bookingRef, outcome.cpOrderId(), outcome.version(), outcome.status().name(),
                outcome.cancelledBy(), outcome.rejectionReason(), outcome.paymentReference(),
                outcome.occurredAt().toInstant().truncatedTo(ChronoUnit.MILLIS)));
        String json = jsonMapper.writeValueAsString(message);

        // MANDATORY joins the caller's transaction and fails without one: a message saved on its own could tell CP
        // about a change that was rolled back
        TransactionTemplate callersTransaction = new TransactionTemplate(shardTransactionManagers.get(shardId));
        callersTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_MANDATORY);
        callersTransaction.executeWithoutResult(status ->
            outcomeRepository.insert(shardId, outcomeId, Topics.BOOKING_OUTCOMES, outcome.cpOrderId(), json, now));
    }
}
