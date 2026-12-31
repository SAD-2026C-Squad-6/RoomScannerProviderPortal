package shrinejar.roomscanner_bookingservice.outcome;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.outcome.model.OutcomeMessage;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionLog;

/**
 * Sends the messages CP has to confirm, and sends each again until it does (contract with CP, "Resends and repeats").
 * It counts sends, not time, so the hour CP has to answer pauses while this service or Kafka is down. Booking runs as
 * two copies: on each shard only the one holding the lock sends.
 */
@Component
@ConditionalOnProperty("app.outbox.relay-enabled")
class OutcomeSender {

    private static final Logger log = LoggerFactory.getLogger(OutcomeSender.class);

    private static final int BATCH_SIZE = 100;
    private static final int SEND_WAIT_SECONDS = 15;   // longer than Kafka's own 10 s limit, so a send has always ended

    private final OutcomeRepository outcomeRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;
    private final AttentionLog attentionLog;
    private final Clock clock;
    private final List<Duration> firstWaits;
    private final Duration laterWait;
    private final int maxSends;

    OutcomeSender(
        OutcomeRepository outcomeRepository,
        KafkaTemplate<String, String> kafkaTemplate,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers,
        AttentionLog attentionLog,
        Clock clock,
        @Value("${app.outcome.first-waits}") List<Duration> firstWaits,
        @Value("${app.outcome.later-wait}") Duration laterWait,
        @Value("${app.outcome.max-sends}") int maxSends
    ) {
        this.outcomeRepository = outcomeRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.shardTransactionManagers = shardTransactionManagers;
        this.attentionLog = attentionLog;
        this.clock = clock;
        this.firstWaits = firstWaits;
        this.laterWait = laterWait;
        this.maxSends = maxSends;
    }

    @Scheduled(fixedDelayString = "${app.outcome.check-delay-ms}")
    void sendDue() {
        for (short shardId : outcomeRepository.getShardIds()) {
            try {
                List<OutcomeMessage> givenUp = new TransactionTemplate(shardTransactionManagers.get(shardId))
                    .execute(status -> sendShard(shardId));
                // Only once that is saved, so a person is told once
                givenUp.forEach(message -> attentionLog.raise(AttentionCode.OUTCOME_NOT_CONFIRMED, Map.of(
                    "outcomeId", message.outcomeId(), "cpOrderId", message.cpOrderId(), "error", noAnswer(message))));
            } catch (DataAccessException | TransactionException ex) {
                // One shard being down does not stop the other
                log.warn("Could not send the outcomes of shard {}, will try again: {}", shardId, ex.toString());
            }
        }
    }

    /** Returns the messages it gave up on. */
    private List<OutcomeMessage> sendShard(short shardId) {
        List<OutcomeMessage> givenUp = new ArrayList<>();
        if (!outcomeRepository.tryLockSending(shardId)) {
            return givenUp;   // the other copy of Booking is sending
        }

        Set<String> unreachable = new HashSet<>();
        for (OutcomeMessage message : outcomeRepository.findDue(shardId, clock.instant(), BATCH_SIZE)) {
            if (message.timesSent() >= maxSends) {
                if (outcomeRepository.stop(shardId, message.outcomeId(), noAnswer(message))) {
                    givenUp.add(message);
                }
            } else if (!unreachable.contains(message.topic())) {
                if (send(message)) {
                    Instant nextSendAt = clock.instant().plus(waitAfter(message.timesSent() + 1));
                    outcomeRepository.markSent(shardId, message.outcomeId(), nextSendAt);
                } else {
                    // Not counted, as CP never got it. Trying the others of this topic would only take 10 seconds each
                    unreachable.add(message.topic());
                }
            }
        }
        return givenUp;
    }

    private Duration waitAfter(int timesSent) {
        return timesSent <= firstWaits.size() ? firstWaits.get(timesSent - 1) : laterWait;
    }

    private static String noAnswer(OutcomeMessage message) {
        return "CP did not confirm it after " + message.timesSent() + " sends";
    }

    private boolean send(OutcomeMessage message) {
        try {
            kafkaTemplate.send(message.topic(), message.cpOrderId(), message.message()).get(SEND_WAIT_SECONDS, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();   // the service is stopping
            return false;
        } catch (RuntimeException | ExecutionException | TimeoutException ex) {
            log.warn("Could not send outcome {} to {}, will try again: {}", message.outcomeId(), message.topic(), ex.toString());
            return false;
        }
    }
}
