package shrinejar.roomscanner_catalogueservice.outbox;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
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

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    @Mock
    private OutboxRepository outboxRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private OutboxRelay relay;

    private final OutboxEvent first = event("first");
    private final OutboxEvent second = event("second");
    private final OutboxEvent third = event("third");

    @BeforeEach
    void setUp() {
        relay = new OutboxRelay(outboxRepository, kafkaTemplate);
    }

    private static OutboxEvent event(String payload) {
        return new OutboxEvent(UUID.randomUUID(), "topic", "room", payload);
    }

    private void saved(OutboxEvent... events) {
        when(outboxRepository.tryLockRelay()).thenReturn(true);
        when(outboxRepository.findUnpublished(anyInt())).thenReturn(List.of(events));
    }

    private void kafkaAccepts(OutboxEvent event) {
        when(kafkaTemplate.send("topic", "room", event.payload())).thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void publishesInOrderThenMarksThemPublished() {
        saved(first, second);
        kafkaAccepts(first);
        kafkaAccepts(second);

        relay.publishPending();

        InOrder order = inOrder(kafkaTemplate, outboxRepository);
        order.verify(kafkaTemplate).send("topic", "room", "first");
        order.verify(kafkaTemplate).send("topic", "room", "second");
        order.verify(outboxRepository).markPublished(List.of(first.eventId(), second.eventId()));
    }

    @Test
    void aFailedSendHoldsBackTheEventsBehindIt() {
        saved(first, second, third);
        kafkaAccepts(first);
        when(kafkaTemplate.send("topic", "room", "second"))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker gone")));

        relay.publishPending();

        verify(kafkaTemplate, never()).send("topic", "room", "third");
        verify(outboxRepository).markPublished(List.of(first.eventId()));
    }

    @Test
    void aTopicThatCannotBeReachedDoesNotHoldBackTheOthers() {
        OutboxEvent forCp = new OutboxEvent(UUID.randomUUID(), "cp.events", "event", "for CP");
        OutboxEvent forCpToo = new OutboxEvent(UUID.randomUUID(), "cp.events", "event", "for CP too");
        saved(forCp, first, forCpToo, second);
        when(kafkaTemplate.send("cp.events", "event", "for CP")).thenThrow(new KafkaException("no such topic"));
        kafkaAccepts(first);
        kafkaAccepts(second);

        relay.publishPending();

        verify(kafkaTemplate, never()).send("cp.events", "event", "for CP too");
        verify(outboxRepository).markPublished(List.of(first.eventId(), second.eventId()));
    }

    @Test
    void marksNothingWhenKafkaIsDown() {
        saved(first);
        when(kafkaTemplate.send("topic", "room", "first")).thenThrow(new KafkaException("no broker"));

        relay.publishPending();

        verify(outboxRepository, never()).markPublished(any());
    }

    @Test
    void doesNothingWhileAnotherInstancePublishes() {
        when(outboxRepository.tryLockRelay()).thenReturn(false);

        relay.publishPending();

        verify(outboxRepository, never()).findUnpublished(anyInt());
        verifyNoInteractions(kafkaTemplate);
    }
}
