package shrinejar.roomscanner_catalogueservice.outbox;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;

/**
 * B4: publishes saved events to Kafka, in the order they were written per topic and at least once. The lock and the
 * published marks share one transaction, so a crash before the commit sends those events again with the same
 * eventId, and consumers drop the copies.
 */
@Component
@ConditionalOnProperty("app.outbox.relay-enabled")
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private static final int BATCH_SIZE = 100;
    private static final int SEND_WAIT_SECONDS = 15;   // longer than Kafka's own delivery timeout, so a send has always ended

    private final OutboxRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    OutboxRelay(OutboxRepository outboxRepository, KafkaTemplate<String, String> kafkaTemplate) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelayString = "${app.outbox.relay-delay-ms}")
    @Transactional
    void publishPending() {
        if (!outboxRepository.tryLockRelay()) {
            return;   // another instance is publishing
        }
        List<UUID> published = new ArrayList<>();
        Set<String> unreachable = new HashSet<>();
        for (OutboxEvent event : outboxRepository.findUnpublished(BATCH_SIZE)) {
            if (unreachable.contains(event.topic())) {
                continue;
            }
            if (send(event)) {
                published.add(event.eventId());
            } else {
                // Later events of this topic wait for this one, so a room's events never overtake each other. Other
                // topics go on: CP creates cp.events, and while it is missing Booking must still get our room events
                unreachable.add(event.topic());
            }
        }
        if (!published.isEmpty()) {
            outboxRepository.markPublished(published);
            log.info("Published {} outbox events", published.size());
        }
    }

    private boolean send(OutboxEvent event) {
        try (Correlation.Scope scope = Correlation.open(event.eventId().toString())) {
            return trySend(event);
        }
    }

    private boolean trySend(OutboxEvent event) {
        try {
            kafkaTemplate.send(event.topic(), event.key(), event.payload()).get(SEND_WAIT_SECONDS, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();   // the service is stopping
            return false;
        } catch (RuntimeException | ExecutionException | TimeoutException ex) {
            log.warn("Could not publish event {} to {}, will retry: {}", event.eventId(), event.topic(), ex.toString());
            return false;
        }
    }
}
