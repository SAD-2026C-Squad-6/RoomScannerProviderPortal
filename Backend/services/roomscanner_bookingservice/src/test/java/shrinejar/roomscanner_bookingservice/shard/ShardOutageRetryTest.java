package shrinejar.roomscanner_bookingservice.shard;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLTransientConnectionException;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.BackOffExecution;

import tools.jackson.core.exc.StreamReadException;

class ShardOutageRetryTest {

	@Test
	void aDownShardIsRetriedWithNoLimit() {
		// how a listener failure arrives: wrapped by Kafka, then Spring's transaction, then the pool or the breaker
		var down = new ListenerExecutionFailedException("listener failed",
				new CannotCreateTransactionException("Could not open JPA EntityManager",
						new SQLTransientConnectionException("Booking shard 0 is unavailable (circuit open)")));

		var execution = ShardOutageRetry.backOffFor(down).start();
		long last = 0;
		for (int i = 0; i < 1000; i++) {
			last = execution.nextBackOff();
			assertThat(last).isNotEqualTo(BackOffExecution.STOP);
		}
		assertThat(last).isEqualTo(30_000);
	}

	@Test
	void aBadMessageKeepsTheDefaultTenTries() {
		var bad = new ListenerExecutionFailedException("listener failed", new StreamReadException(null, "Unexpected character"));

		assertThat(ShardOutageRetry.backOffFor(bad)).isNull();
		assertThat(ShardOutageRetry.backOffFor(new IllegalStateException("bug"))).isNull();
	}
}
