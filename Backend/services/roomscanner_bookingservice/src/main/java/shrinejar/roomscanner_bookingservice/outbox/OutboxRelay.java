package shrinejar.roomscanner_bookingservice.outbox;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends the saved events of every shard to Kafka, in the order they were written and at least once. Booking runs as
 * two copies: on each shard only the one holding the lock sends, because two at once could swap a room's messages.
 * The lock and the published marks share one transaction, so a crash before the commit sends those events again with
 * the same eventId.
 */
@Component
@ConditionalOnProperty("app.outbox.relay-enabled")
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private static final int BATCH_SIZE = 100;
    private static final int SEND_WAIT_SECONDS = 15;   // longer than Kafka's own 10 s limit, so a send has always ended

    private final OutboxRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;

    OutboxRelay(
        OutboxRepository outboxRepository,
        KafkaTemplate<String, String> kafkaTemplate,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers
    ) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.shardTransactionManagers = shardTransactionManagers;
    }

    @Scheduled(fixedDelayString = "${app.outbox.relay-delay-ms}")
    void publishPending() {
        for (short shardId : outboxRepository.getShardIds()) {
            try {
                new TransactionTemplate(shardTransactionManagers.get(shardId))
                    .executeWithoutResult(status -> publishShard(shardId));
            } catch (DataAccessException | TransactionException ex) {
                // One shard being down does not stop the other
                log.warn("Could not send the events of shard {}, will try again: {}", shardId, ex.toString());
            }
        }
    }

    private void publishShard(short shardId) {
        if (!outboxRepository.tryLockRelay(shardId)) {
            return;   // the other copy of Booking is sending
        }

        List<UUID> published = new ArrayList<>();
        Set<String> unreachable = new HashSet<>();
        for (OutboxEvent event : outboxRepository.findUnpublished(shardId, BATCH_SIZE)) {
            if (unreachable.contains(event.topic())) {
                continue;
            }
            if (send(event)) {
                published.add(event.eventId());
            } else {
                // Later events of this topic wait for this one, so they never overtake it. Other topics go on
                unreachable.add(event.topic());
            }
        }

        if (!published.isEmpty()) {
            outboxRepository.markPublished(shardId, published);
        }
    }

    private boolean send(OutboxEvent event) {
        try {
            // Wait for Kafka to confirm, so that only a delivered event is marked as published
            kafkaTemplate.send(event.topic(), event.key(), event.payload()).get(SEND_WAIT_SECONDS, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();   // the service is stopping
            return false;
        } catch (RuntimeException | ExecutionException | TimeoutException ex) {
            log.warn("Could not send event {} to {}, will try again: {}", event.eventId(), event.topic(), ex.toString());
            return false;
        }
    }
}
