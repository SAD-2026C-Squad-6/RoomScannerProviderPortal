package shrinejar.roomscanner_bookingservice.outcome;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;

import shrinejar.roomscanner_bookingservice.outcome.model.OutcomeMessage;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionLog;

@ExtendWith(MockitoExtension.class)
class OutcomeSenderTest {

    private static final short SHARD_0 = 0;
    private static final short SHARD_1 = 1;
    private static final Instant NOW = Instant.parse("2027-01-10T14:00:00Z");

    @Mock
    private OutcomeRepository outcomeRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    private PlatformTransactionManager transactionManager0;

    @Mock
    private PlatformTransactionManager transactionManager1;

    @Mock
    private AttentionLog attentionLog;

    private OutcomeSender sender;

    @BeforeEach
    void setUp() {
        // The waits in application.properties
        sender = new OutcomeSender(outcomeRepository, kafkaTemplate,
            Map.of(SHARD_0, transactionManager0, SHARD_1, transactionManager1), attentionLog, Clock.fixed(NOW, ZoneOffset.UTC),
            List.of(Duration.ofSeconds(5), Duration.ofSeconds(1), Duration.ofSeconds(3), Duration.ofSeconds(9)), Duration.ofSeconds(60), 64);
        when(outcomeRepository.getShardIds()).thenReturn(new LinkedHashSet<>(List.of(SHARD_0, SHARD_1)));
        lenient().when(outcomeRepository.tryLockSending(anyShort())).thenReturn(true);
        lenient().when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
    }

    private static OutcomeMessage message(String outcomeId, String topic, int timesSent) {
        return new OutcomeMessage(outcomeId, topic, "order-1", "message " + outcomeId, timesSent);
    }

    private void due(short shardId, OutcomeMessage... messages) {
        when(outcomeRepository.findDue(eq(shardId), eq(NOW), anyInt())).thenReturn(List.of(messages));
    }

    @ParameterizedTest
    @CsvSource({"0, 5", "1, 1", "2, 3", "3, 9", "4, 60", "63, 60"})
    void theNextSendComesAfterTheAgreedWait(int timesSent, int seconds) {
        due(SHARD_0, message("a", "booking.outcome", timesSent));

        sender.sendDue();

        verify(kafkaTemplate).send("booking.outcome", "order-1", "message a");
        verify(outcomeRepository).markSent(SHARD_0, "a", NOW.plusSeconds(seconds));
        verifyNoInteractions(attentionLog);
    }

    @Test
    void after64SendsItStopsAndAPersonIsTold() {
        due(SHARD_0, message("a", "booking.outcome", 64));
        when(outcomeRepository.stop(eq(SHARD_0), eq("a"), anyString())).thenReturn(true);

        sender.sendDue();

        verifyNoInteractions(kafkaTemplate);
        verify(attentionLog).raise(AttentionCode.OUTCOME_NOT_CONFIRMED,
            Map.of("outcomeId", "a", "cpOrderId", "order-1", "error", "CP did not confirm it after 64 sends"));
    }

    @Test
    void nobodyIsToldWhenTheConfirmationCameAtTheLastMoment() {
        due(SHARD_0, message("a", "booking.outcome", 64));
        when(outcomeRepository.stop(eq(SHARD_0), eq("a"), anyString())).thenReturn(false);

        sender.sendDue();

        verifyNoInteractions(attentionLog);
    }

    @Test
    void aSendThatDidNotReachKafkaIsNotCountedAndHoldsBackOnlyItsTopic() {
        due(SHARD_0, message("a", "booking.outcome", 0), message("b", "booking.outcome", 0), message("c", "other", 0));
        when(kafkaTemplate.send("booking.outcome", "order-1", "message a"))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker gone")));

        sender.sendDue();

        verify(kafkaTemplate, never()).send("booking.outcome", "order-1", "message b");
        verify(outcomeRepository, never()).markSent(eq(SHARD_0), eq("a"), any());
        verify(outcomeRepository, never()).markSent(eq(SHARD_0), eq("b"), any());
        verify(outcomeRepository).markSent(eq(SHARD_0), eq("c"), any());
    }

    @Test
    void doesNothingWhileTheOtherCopyIsSending() {
        when(outcomeRepository.tryLockSending(anyShort())).thenReturn(false);

        sender.sendDue();

        verify(outcomeRepository, never()).findDue(anyShort(), any(), anyInt());
        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void aShardThatIsDownDoesNotStopTheOther() {
        when(transactionManager0.getTransaction(any())).thenThrow(new CannotCreateTransactionException("shard 0 is down"));
        due(SHARD_1, message("a", "booking.outcome", 0));

        sender.sendDue();

        verify(outcomeRepository).markSent(SHARD_1, "a", NOW.plusSeconds(5));
        verify(attentionLog, never()).raise(any(), anyMap());
    }
}
