package shrinejar.roomscanner_bookingservice.shared.kafka;

import java.sql.SQLTransientConnectionException;

import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.util.backoff.FixedBackOff;

import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionLog;

/**
 * How every @KafkaListener in this service treats a failure:
 * a message that can never work is set aside on the dead-letter topic at once;
 * a message for a shard that is down waits until the shard is back, however long that takes;
 * any other failure is tried a few times and then set aside, so it cannot hold up the messages behind it.
 */
@Configuration
class KafkaListenerConfig {

    private static final long FIRST_WAIT_MS = 1_000;
    private static final long LONGEST_WAIT_MS = 30_000;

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
        handler.setBackOffFunction((record, ex) -> waitFor(ex));
        handler.addNotRetryableExceptions(InvalidMessageException.class);
        return handler;
    }

    // Null means the normal number of tries
    static BackOff waitFor(Throwable ex) {
        if (!isShardDown(ex)) {
            return null;
        }
        // 1, 2, 4 ... 30 seconds, with no limit on the number of tries
        ExponentialBackOff untilBack = new ExponentialBackOff(FIRST_WAIT_MS, 2);
        untilBack.setMaxInterval(LONGEST_WAIT_MS);
        return untilBack;
    }

    // No connection could be opened, or an open one broke: during a query, or during the commit or rollback
    private static boolean isShardDown(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof CannotCreateTransactionException
                || cause instanceof TransactionSystemException
                || cause instanceof DataAccessResourceFailureException
                || cause instanceof SQLTransientConnectionException) {
                return true;
            }
        }
        return false;
    }
}
