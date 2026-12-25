package shrinejar.roomscanner_bookingservice.shard;

import java.sql.SQLTransientConnectionException;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.util.backoff.FixedBackOff;

import shrinejar.roomscanner_bookingservice.shared.DeadLetters;
import tools.jackson.core.JacksonException;

/**
 * Kafka messages for a Booking shard that is down wait until it is back: retried every 1, 2, 4 ... 30 s with no
 * limit, so a guest request is never skipped. Any other failure keeps Spring's 10 quick tries and is then parked on
 * the dead-letter topic with DLQ_MESSAGE (DeadLetters), so it cannot hold up the topic for good and can be replayed
 * once fixed. A message that is not valid JSON never parses on a retry, so it is parked at once. The wait holds up only that
 * shard's own topic (ShardInbox), so the other shard's messages keep flowing.
 */
@Configuration
class ShardOutageRetry {

	@Bean
	DefaultErrorHandler kafkaErrorHandler(DeadLetters deadLetters) {
		var handler = new DefaultErrorHandler(deadLetters.recoverer(), new FixedBackOff(0, 9));
		handler.setBackOffFunction((record, e) -> backOffFor(e));
		handler.addNotRetryableExceptions(JacksonException.class);
		return handler;
	}

	/** Unlimited back-off while a shard is unreachable; null keeps the default. */
	static BackOff backOffFor(Throwable e) {
		return shardUnreachable(e) ? untilBack() : null;
	}

	static boolean shardUnreachable(Throwable e) {
		for (var t = e; t != null; t = t.getCause()) {
			// a refused or timed-out connection (or an open breaker), as JDBC, Hibernate or Spring reports it
			if (t instanceof SQLTransientConnectionException || t instanceof CannotCreateTransactionException
					|| t instanceof DataAccessResourceFailureException) {
				return true;
			}
		}
		return false;
	}

	private static BackOff untilBack() {
		var backOff = new ExponentialBackOff(1000, 2);
		backOff.setMaxInterval(30_000);
		backOff.setMaxElapsedTime(Long.MAX_VALUE);
		return backOff;
	}
}
