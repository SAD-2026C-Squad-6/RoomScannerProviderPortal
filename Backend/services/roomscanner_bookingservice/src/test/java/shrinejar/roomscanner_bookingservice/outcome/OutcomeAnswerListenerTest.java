package shrinejar.roomscanner_bookingservice.outcome;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_bookingservice.shared.kafka.ShardForwarder;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionLog;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OutcomeAnswerListenerTest {

    private static final short SHARD_1 = 1;
    private static final String OUTCOME_ID = "52-0f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f";   // bucket 52 is on shard 1
    private static final Instant NOW = Instant.parse("2027-01-10T14:00:00Z");

    @Mock
    private OutcomeRepository outcomeRepository;

    @Mock
    private ShardForwarder shardForwarder;

    @Mock
    private AttentionLog attentionLog;

    private OutcomeAnswerListener listener;

    @BeforeEach
    void setUp() {
        listener = new OutcomeAnswerListener(outcomeRepository, shardForwarder, attentionLog, new JsonMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("cp.responses", 0, 0, OUTCOME_ID, value);
    }

    private static String answer(String result) {
        return "{\"operation\": \"booking.outcome.record\", \"correlationId\": \"" + OUTCOME_ID + "\", " + result + "}";
    }

    @ParameterizedTest
    @ValueSource(strings = {"booking.outcome.record", "payout.status.record"})
    void anAnswerGoesToTheShardItsIdNames(String operation) {
        ConsumerRecord<String, String> record = record(answer("\"ok\": true").replace("booking.outcome.record", operation));

        listener.onAnswer(record);

        verify(shardForwarder).forward(record, SHARD_1);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
        "", "not json", "[]", "{}",
        "{\"operation\": \"rating.stats.get\", \"correlationId\": \"" + OUTCOME_ID + "\", \"ok\": true}",
        "{\"operation\": \"booking.outcome.record\", \"ok\": true}",
        "{\"operation\": \"booking.outcome.record\", \"correlationId\": \"out_01HQe001\", \"ok\": true}",
        "{\"operation\": \"booking.outcome.record\", \"correlationId\": {\"a\": 1}, \"ok\": true}"
    })
    void answersForOthersAndBrokenOnesAreIgnored(String value) {
        listener.onAnswer(record(value));

        verifyNoInteractions(shardForwarder, outcomeRepository, attentionLog);
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "true"})
    void aRecordedOutcomeIsConfirmedAlsoWhenCpHadItAlready(String duplicate) {
        listener.handle(SHARD_1, answer("\"ok\": true, \"data\": {\"recorded\": true, \"duplicate\": " + duplicate + "}, \"error\": null"));

        verify(outcomeRepository).confirm(SHARD_1, OUTCOME_ID, NOW);
        verifyNoInteractions(attentionLog);
    }

    @ParameterizedTest
    @ValueSource(strings = {"INVALID_REQUEST", "NOT_FOUND"})
    void aRefusalStopsTheSendingAndAPersonIsTold(String code) {
        when(outcomeRepository.stop(eq(SHARD_1), eq(OUTCOME_ID), contains(code))).thenReturn(true);

        listener.handle(SHARD_1, answer("\"ok\": false, \"data\": null, \"error\": {\"code\": \"" + code + "\", \"message\": \"No\", \"details\": []}"));

        verify(attentionLog).raise(eq(AttentionCode.OUTCOME_NOT_CONFIRMED), any());
    }

    @Test
    void aRefusalThatArrivesTwiceIsToldOnce() {
        when(outcomeRepository.stop(eq(SHARD_1), eq(OUTCOME_ID), any())).thenReturn(false);

        listener.handle(SHARD_1, answer("\"ok\": false, \"error\": {\"code\": \"NOT_FOUND\"}"));

        verifyNoInteractions(attentionLog);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "\"ok\": false, \"error\": {\"code\": \"INTERNAL\"}", "\"ok\": false", "\"ok\": true", "\"ok\": true, \"data\": {\"recorded\": false}", "\"ok\": \"maybe\""
    })
    void anyOtherAnswerLetsTheSendingGoOn(String result) {
        listener.handle(SHARD_1, answer(result));

        verifyNoInteractions(outcomeRepository, attentionLog);
    }
}
