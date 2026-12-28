package shrinejar.roomscanner_bookingservice.outbox;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    private static final short SHARD_0 = 0;
    private static final short SHARD_1 = 1;

    @Mock
    private OutboxRepository outboxRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    private PlatformTransactionManager transactionManager0;

    @Mock
    private PlatformTransactionManager transactionManager1;

    private OutboxRelay relay;

    private final OutboxEvent first = event("topic", "first");
    private final OutboxEvent second = event("topic", "second");
    private final OutboxEvent third = event("topic", "third");

    @BeforeEach
    void setUp() {
        relay = new OutboxRelay(outboxRepository, kafkaTemplate, Map.of(SHARD_0, transactionManager0, SHARD_1, transactionManager1));
        when(outboxRepository.getShardIds()).thenReturn(new LinkedHashSet<>(List.of(SHARD_0, SHARD_1)));
        lenient().when(outboxRepository.tryLockRelay(anyShort())).thenReturn(true);
        lenient().when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
    }

    private static OutboxEvent event(String topic, String payload) {
        return new OutboxEvent(UUID.randomUUID(), topic, "room", payload);
    }

    private void saved(short shardId, OutboxEvent... events) {
        when(outboxRepository.findUnpublished(eq(shardId), anyInt())).thenReturn(List.of(events));
    }

    @Test
    void sendsInOrderThenMarksThemPublished() {
        saved(SHARD_0, first, second);

        relay.publishPending();

        InOrder order = inOrder(kafkaTemplate, outboxRepository);
        order.verify(kafkaTemplate).send("topic", "room", "first");
        order.verify(kafkaTemplate).send("topic", "room", "second");
        order.verify(outboxRepository).markPublished(SHARD_0, List.of(first.eventId(), second.eventId()));
    }

    @Test
    void aFailedSendHoldsBackTheEventsBehindItButNotOtherTopics() {
        OutboxEvent other = event("other", "other");
        saved(SHARD_0, first, second, other, third);
        when(kafkaTemplate.send("topic", "room", "second")).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker gone")));

        relay.publishPending();

        verify(kafkaTemplate, never()).send("topic", "room", "third");
        verify(outboxRepository).markPublished(SHARD_0, List.of(first.eventId(), other.eventId()));
    }

    @Test
    void marksNothingWhenKafkaIsDown() {
        saved(SHARD_0, first);
        when(kafkaTemplate.send("topic", "room", "first")).thenThrow(new KafkaException("no broker"));

        relay.publishPending();

        verify(outboxRepository, never()).markPublished(anyShort(), any());
    }

    @Test
    void doesNothingWhileTheOtherCopyIsSending() {
        when(outboxRepository.tryLockRelay(anyShort())).thenReturn(false);

        relay.publishPending();

        verify(outboxRepository, never()).findUnpublished(anyShort(), anyInt());
        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void aShardThatIsDownDoesNotStopTheOther() {
        when(transactionManager0.getTransaction(any())).thenThrow(new CannotCreateTransactionException("shard 0 is down"));
        saved(SHARD_1, first);

        relay.publishPending();

        verify(outboxRepository).markPublished(SHARD_1, List.of(first.eventId()));
    }
}
