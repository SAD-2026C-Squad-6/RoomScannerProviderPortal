package shrinejar.roomscanner_bookingservice.shared.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import shrinejar.roomscanner_bookingservice.shared.event.Topics;

/** The way through a shard's own topic: ShardForwarder on the way in, ShardInbox on the way out. */
@ExtendWith(MockitoExtension.class)
class ShardForwarderTest {

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private final ConsumerRecord<String, String> received = new ConsumerRecord<>("some.topic", 2, 7L, "room-1", "{\"a\":1}");

    @Test
    void passesTheMessageOnUnchangedAndSaysWhereItCameFrom() {
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));

        new ShardForwarder(kafkaTemplate).forward(received, (short) 1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo(Topics.SHARD_1);
        assertThat(sent.getValue().key()).isEqualTo("room-1");
        assertThat(sent.getValue().value()).isEqualTo("{\"a\":1}");
        assertThat(sent.getValue().headers().lastHeader(ShardForwarder.SOURCE_HEADER).value())
            .isEqualTo("some.topic".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void failsWhenKafkaRefusesSoTheMessageIsTriedAgain() {
        when(kafkaTemplate.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker gone")));

        assertThatThrownBy(() -> new ShardForwarder(kafkaTemplate).forward(received, (short) 0))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining(Topics.SHARD_0);
    }

    @Test
    void theInboxGivesItToTheHandlerOfTheFirstTopicOnTheRightShard() {
        ShardMessageHandler handler = mock(ShardMessageHandler.class);
        when(handler.sourceTopic()).thenReturn("some.topic");
        ConsumerRecord<String, String> forwarded = new ConsumerRecord<>(Topics.SHARD_1, 0, 0L, "room-1", "{\"a\":1}");
        forwarded.headers().add(ShardForwarder.SOURCE_HEADER, "some.topic".getBytes(StandardCharsets.UTF_8));

        new ShardInbox(List.of(handler)).onShard1(forwarded);

        verify(handler).handle((short) 1, "{\"a\":1}");
        assertThat(KafkaTrace.source(forwarded)).isEqualTo(" (from some.topic)");
        assertThat(KafkaTrace.source(received)).isEmpty();
    }

    @Test
    void theInboxRefusesAMessageNobodyHandles() {
        assertThatThrownBy(() -> new ShardInbox(List.of()).onShard0(new ConsumerRecord<>(Topics.SHARD_0, 0, 0L, "room-1", "{}")))
            .isInstanceOf(InvalidMessageException.class);
    }
}
