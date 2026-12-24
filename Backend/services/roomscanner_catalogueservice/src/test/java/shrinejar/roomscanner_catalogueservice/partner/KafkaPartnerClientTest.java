package shrinejar.roomscanner_catalogueservice.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Asking CP: one message, sent again unchanged while CP is silent, and a reply matched by correlationId. */
@ExtendWith(MockitoExtension.class)
class KafkaPartnerClientTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final PartnerProperties PROPERTIES = new PartnerProperties("pp.requests", "pp.responses",
        "cp.requests", "cp.responses",
        List.of(Duration.ofMillis(60), Duration.ofMillis(20), Duration.ofMillis(20), Duration.ofMillis(20)));

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private KafkaPartnerClient client;

    private final List<ProducerRecord<String, String>> sent = new ArrayList<>();

    @BeforeEach
    void setUp() {
        client = new KafkaPartnerClient(kafkaTemplate, new PartnerMessages(JSON), PROPERTIES);
    }

    /** Plays CP: called for every message sent, with how many went out so far. A null reply is silence. */
    private void cp(Function<Integer, String> reply) {
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenAnswer(call -> {
            ProducerRecord<String, String> record = call.getArgument(0);
            sent.add(record);
            String json = reply.apply(sent.size());
            if (json != null) {
                client.accept(correlationId(record), JSON.readTree(json));
            }
            return CompletableFuture.completedFuture(null);
        });
    }

    private static String correlationId(ProducerRecord<String, String> record) {
        return JSON.readTree(record.value()).get("correlationId").stringValue();
    }

    private static String header(ProducerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value());
    }

    @Test
    void sendsTheAgreedEnvelopeAndReturnsTheData() {
        cp(count -> "{\"ok\": true, \"data\": {\"totalReviews\": 7}, \"error\": null}");

        JsonNode data = client.ask("rating.stats.get", "provider-1", Map.of("providerId", "provider-1"));

        assertThat(data.get("totalReviews").intValue()).isEqualTo(7);
        assertThat(sent).hasSize(1);
        ProducerRecord<String, String> record = sent.getFirst();
        assertThat(record.topic()).isEqualTo("cp.requests");
        assertThat(record.key()).isEqualTo("provider-1");
        JsonNode message = JSON.readTree(record.value());
        assertThat(message.propertyNames()).containsExactlyInAnyOrder("schemaVersion", "messageId", "correlationId",
            "operation", "source", "target", "sentAt", "data");
        assertThat(message.get("schemaVersion").stringValue()).isEqualTo("1.0");
        assertThat(message.get("operation").stringValue()).isEqualTo("rating.stats.get");
        assertThat(message.get("source").stringValue()).isEqualTo("sea:pp");
        assertThat(message.get("target").stringValue()).isEqualTo("sea:cp");
        assertThat(message.get("sentAt").stringValue()).endsWith("Z");
        assertThat(message.get("data").get("providerId").stringValue()).isEqualTo("provider-1");
        assertThat(header(record, "correlationId")).isEqualTo(correlationId(record));
        assertThat(header(record, "replyTopic")).isEqualTo("cp.responses");
    }

    @Test
    void resendsTheSameMessageUntilCpAnswers() {
        cp(count -> count < 3 ? null : "{\"ok\": true, \"data\": {}}");

        client.ask("rating.stats.get", "p", Map.of());

        assertThat(sent).hasSize(3);
        assertThat(sent).extracting(ProducerRecord::value).containsOnly(sent.getFirst().value());
    }

    @Test
    void givesUpAfterTheLastResendAndDropsALateReply() {
        cp(count -> null);

        assertThatThrownBy(() -> client.ask("rating.stats.get", "p", Map.of()))
            .isInstanceOf(PartnerUnavailableException.class).hasMessageContaining("rating.stats.get");

        assertThat(sent).hasSize(4);   // the first send and 3 resends
        assertThat(client.accept(correlationId(sent.getFirst()), JSON.readTree("{\"ok\": true, \"data\": {}}"))).isFalse();
    }

    @Test
    void passesOnCpsError() {
        cp(count -> """
            {"ok": false, "data": null, "error": {"code": "INVALID_SCOPE", "message": "Unknown scope",
             "details": [{"field": "scope", "issue": "Use OVERALL"}]}}""");

        assertThatThrownBy(() -> client.ask("rating.stats.get", "p", Map.of()))
            .isInstanceOfSatisfying(PartnerException.class, ex -> assertThat(ex.error()).isEqualTo(
                new PartnerError("INVALID_SCOPE", "Unknown scope", List.of(new PartnerError.Detail("scope", "Use OVERALL")))));
        assertThat(sent).hasSize(1);   // an error is an answer, so nothing is sent again
    }

    @Test
    void anErrorWithoutDetailsIsStillAnError() {
        cp(count -> "{\"ok\": false}");

        assertThatThrownBy(() -> client.ask("rating.stats.get", "p", Map.of()))
            .isInstanceOfSatisfying(PartnerException.class, ex -> assertThat(ex.error().code()).isEqualTo("UNKNOWN"));
    }

    @Test
    void aFailedSendIsTriedAgainLikeAMissingReply() {
        when(kafkaTemplate.send(any(ProducerRecord.class)))
            .thenThrow(new KafkaException("Kafka is down"))
            .thenReturn(CompletableFuture.failedFuture(new KafkaException("Timed out")))
            .thenAnswer(call -> {
                client.accept(correlationId(call.getArgument(0)), JSON.readTree("{\"ok\": true, \"data\": {}}"));
                return CompletableFuture.completedFuture(null);
            });

        client.ask("rating.stats.get", "p", Map.of());

        verify(kafkaTemplate, times(3)).send(any(ProducerRecord.class));
    }

    @Test
    void ignoresAReplyNobodyAskedFor() {
        assertThat(client.accept("booking-asked-this", JSON.readTree("{\"ok\": true}"))).isFalse();
    }
}
