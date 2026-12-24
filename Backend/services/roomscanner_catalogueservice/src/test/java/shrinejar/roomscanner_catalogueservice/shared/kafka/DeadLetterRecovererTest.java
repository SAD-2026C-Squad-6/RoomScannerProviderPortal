package shrinejar.roomscanner_catalogueservice.shared.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Map;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.ListenerExecutionFailedException;

import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionLog;

/** A message that failed for good is set aside first, then a person is told; never told about one that was lost. */
@ExtendWith(MockitoExtension.class)
class DeadLetterRecovererTest {

    @Mock
    private ConsumerRecordRecoverer publisher;

    @Mock
    private AttentionLog attentionLog;

    private final ConsumerRecord<String, String> record =
        new ConsumerRecord<>("provider.profile-changed", 2, 41L, "provider-1", "{not json");

    @Test
    void setsTheMessageAsideAndRaisesDlqMessageWithTheCause() {
        Exception failure = new ListenerExecutionFailedException("Listener failed",
            new InvalidMessageException("The message is not JSON"));

        new DeadLetterRecoverer(publisher, attentionLog).accept(record, failure);

        verify(publisher).accept(record, failure);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, ?>> details = ArgumentCaptor.forClass(Map.class);
        verify(attentionLog).raise(eq(AttentionCode.DLQ_MESSAGE), details.capture());
        Map<String, Object> raised = Map.copyOf(details.getValue());
        assertThat(raised).containsEntry("topic", "provider.profile-changed")
            .containsEntry("partition", 2)
            .containsEntry("offset", 41L)
            .containsEntry("key", "provider-1")
            .containsEntry("error", "InvalidMessageException: The message is not JSON");
    }

    @Test
    void raisesNothingWhenTheMessageCouldNotBeSetAside() {
        doThrow(new IllegalStateException("Kafka down")).when(publisher).accept(any(), any());

        assertThatThrownBy(() -> new DeadLetterRecoverer(publisher, attentionLog).accept(record, new RuntimeException("x")))
            .isInstanceOf(IllegalStateException.class);   // the error handler keeps the message and tries again
        verifyNoInteractions(attentionLog);
    }
}
