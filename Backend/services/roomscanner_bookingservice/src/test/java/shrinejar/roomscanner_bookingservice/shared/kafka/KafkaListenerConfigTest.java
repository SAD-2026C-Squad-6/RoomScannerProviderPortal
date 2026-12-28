package shrinejar.roomscanner_bookingservice.shared.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLTransientConnectionException;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.util.backoff.BackOffExecution;

class KafkaListenerConfigTest {

    @Test
    void aMessageForAShardThatIsDownIsRetriedWithNoLimit() {
        // How the failure arrives: wrapped by Kafka, then by Spring's transaction, then the connection pool's own error
        Exception down = new ListenerExecutionFailedException("Listener failed",
            new CannotCreateTransactionException("Could not open JDBC Connection",
                new SQLTransientConnectionException("shard-0-pool - Connection is not available")));

        BackOffExecution waits = KafkaListenerConfig.waitFor(down).start();

        assertThat(waits.nextBackOff()).isEqualTo(1_000);
        long last = 0;
        for (int i = 0; i < 1000; i++) {
            last = waits.nextBackOff();
            assertThat(last).isNotEqualTo(BackOffExecution.STOP);
        }
        assertThat(last).isEqualTo(30_000);
    }

    @Test
    void aConnectionThatBreaksHalfwayCountsAsDownToo() {
        assertThat(KafkaListenerConfig.waitFor(new ListenerExecutionFailedException("Listener failed",
            new DataAccessResourceFailureException("The connection was closed")))).isNotNull();
        assertThat(KafkaListenerConfig.waitFor(new ListenerExecutionFailedException("Listener failed",
            new TransactionSystemException("JDBC rollback failed")))).isNotNull();
    }

    @Test
    void anyOtherFailureKeepsTheNormalNumberOfTries() {
        assertThat(KafkaListenerConfig.waitFor(new IllegalStateException("bug"))).isNull();
    }
}
