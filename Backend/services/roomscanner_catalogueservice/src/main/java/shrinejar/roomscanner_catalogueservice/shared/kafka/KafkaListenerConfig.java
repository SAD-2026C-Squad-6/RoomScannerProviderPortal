package shrinejar.roomscanner_catalogueservice.shared.kafka;

import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import shrinejar.roomscanner_catalogueservice.shared.event.Topics;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionLog;

/**
 * How every @KafkaListener in this service treats a failure: try again a few times for passing faults (the
 * database restarting), then set the message aside on the dead-letter topic and raise DLQ_MESSAGE, so one bad
 * message never blocks the ones behind it. A message that can never work is set aside at once.
 */
@Configuration
class KafkaListenerConfig {

    @Bean
    DefaultErrorHandler kafkaErrorHandler(
        KafkaTemplate<String, String> kafkaTemplate,
        AttentionLog attentionLog,
        @Value("${app.kafka.retry.attempts}") int attempts,
        @Value("${app.kafka.retry.interval-ms}") long intervalMs) {
        // Partition -1: Kafka picks one, as the dead-letter topic need not have as many partitions as the source
        DeadLetterPublishingRecoverer publisher = new DeadLetterPublishingRecoverer(kafkaTemplate,
            (record, ex) -> new TopicPartition(Topics.DEAD_LETTER, -1));
        DefaultErrorHandler handler = new DefaultErrorHandler(new DeadLetterRecoverer(publisher, attentionLog),
            new FixedBackOff(intervalMs, attempts - 1L));   // the first try plus the retries
        handler.addNotRetryableExceptions(InvalidMessageException.class);
        return handler;
    }
}
