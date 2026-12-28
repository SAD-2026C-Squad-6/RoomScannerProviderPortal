package shrinejar.roomscanner_catalogueservice.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;

import shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Answering CP: every request we own gets one reply, right or wrong, and nobody else's request is touched. */
@ExtendWith(MockitoExtension.class)
class PartnerRequestListenerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final PartnerProperties PROPERTIES = new PartnerProperties("pp.requests", "pp.responses",
        "cp.requests", "cp.responses", List.of(Duration.ofSeconds(1)));
    private static final String CITIES = "catalogue.cities.list";

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    private PartnerEventHandler eventHandler;

    @Captor
    private ArgumentCaptor<ProducerRecord<String, String>> sent;

    @BeforeEach
    void takesFavourites() {
        lenient().when(eventHandler.operation()).thenReturn("event.favorited");
    }

    private static PartnerRequestHandler handler(String operation, Function<PartnerRequest, Object> answer) {
        return new PartnerRequestHandler() {
            @Override
            public String operation() {
                return operation;
            }

            @Override
            public Object handle(PartnerRequest request) {
                return answer.apply(request);
            }
        };
    }

    private PartnerRequestListener listener(PartnerRequestHandler... handlers) {
        return new PartnerRequestListener(List.of(handlers), List.of(eventHandler), kafkaTemplate, new PartnerMessages(JSON), PROPERTIES);
    }

    private static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("pp.requests", 0, 0L, "key", value);
    }

    private static ConsumerRecord<String, String> request(String operation) {
        return record("""
            {"schemaVersion": "1.0", "messageId": "m-1", "correlationId": "c-1", "operation": "%s", "source": "sea:cp",
             "target": "sea:pp", "sentAt": "2026-12-24T03:00:00Z", "data": {"country": "VN"}}""".formatted(operation));
    }

    private void kafkaAccepts() {
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));
    }

    private JsonNode reply() {
        verify(kafkaTemplate).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo("pp.responses");
        assertThat(sent.getValue().key()).isEqualTo("c-1");
        assertThat(new String(sent.getValue().headers().lastHeader("correlationId").value())).isEqualTo("c-1");
        JsonNode reply = JSON.readTree(sent.getValue().value());
        assertThat(reply.get("correlationId").stringValue()).isEqualTo("c-1");
        return reply;
    }

    @Test
    void answersWithTheHandlersData() {
        kafkaAccepts();

        listener(handler(CITIES, request -> {
            assertThat(request.messageId()).isEqualTo("m-1");
            assertThat(Correlation.current()).isEqualTo("c-1");
            return Map.of("country", request.data().get("country"));
        })).onRequest(request(CITIES));

        JsonNode reply = reply();
        assertThat(reply.get("ok").booleanValue()).isTrue();
        assertThat(reply.get("error").isNull()).isTrue();
        assertThat(reply.get("data").get("country").stringValue()).isEqualTo("VN");
        assertThat(reply.get("operation").stringValue()).isEqualTo(CITIES);
        assertThat(reply.get("schemaVersion").stringValue()).isEqualTo("1.0");
        assertThat(reply.get("source").stringValue()).isEqualTo("sea:pp");
        assertThat(reply.get("target").stringValue()).isEqualTo("sea:cp");
        assertThat(reply.get("messageId").stringValue()).isNotEqualTo("m-1");
    }

    @Test
    void answersWithTheHandlersRefusal() {
        kafkaAccepts();

        listener(handler(CITIES, request -> {
            throw new PartnerException("NOT_FOUND", "No such provider");
        })).onRequest(request(CITIES));

        JsonNode reply = reply();
        assertThat(reply.get("ok").booleanValue()).isFalse();
        assertThat(reply.get("data").isNull()).isTrue();
        assertThat(reply.get("error").get("code").stringValue()).isEqualTo("NOT_FOUND");
        assertThat(reply.get("error").get("message").stringValue()).isEqualTo("No such provider");
        assertThat(reply.get("error").get("details").isArray()).isTrue();
    }

    @Test
    void answersInternalOnAnUnexpectedFailureWithoutSayingWhy() {
        kafkaAccepts();

        listener(handler(CITIES, request -> {
            throw new IllegalStateException("connection to catalogue-db refused");
        })).onRequest(request(CITIES));

        JsonNode reply = reply();
        assertThat(reply.get("error").get("code").stringValue()).isEqualTo("INTERNAL");
        assertThat(reply.toString()).doesNotContain("catalogue-db");
    }

    @Test
    void leavesOtherServicesRequestsAlone() {
        listener(handler(CITIES, request -> Map.of())).onRequest(request("booking.create"));

        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void refusesARequestWithoutAMessageIdOrInAnotherVersion() {
        kafkaAccepts();

        listener(handler(CITIES, request -> Map.of()))
            .onRequest(record("{\"schemaVersion\": \"1.0\", \"correlationId\": \"c-1\", \"operation\": \"" + CITIES + "\"}"));

        assertThat(reply().get("error").get("details").get(0).get("field").stringValue()).isEqualTo("messageId");

        listener(handler(CITIES, request -> Map.of())).onRequest(record(
            "{\"schemaVersion\": \"2.0\", \"messageId\": \"m\", \"correlationId\": \"c-1\", \"operation\": \"" + CITIES + "\"}"));

        verify(kafkaTemplate, org.mockito.Mockito.times(2)).send(sent.capture());
        JsonNode error = JSON.readTree(sent.getValue().value()).get("error");
        assertThat(error.get("code").stringValue()).isEqualTo("INVALID_REQUEST");
        assertThat(error.get("details").get(0).get("field").stringValue()).isEqualTo("schemaVersion");
    }

    @Test
    void setsAsideAMessageItCannotAnswer() {
        PartnerRequestListener listener = listener(handler(CITIES, request -> Map.of()));

        assertThatThrownBy(() -> listener.onRequest(record("{not json"))).isInstanceOf(InvalidMessageException.class);
        assertThatThrownBy(() -> listener.onRequest(record(null))).isInstanceOf(InvalidMessageException.class);
        assertThatThrownBy(() -> listener.onRequest(record("{}"))).isInstanceOf(InvalidMessageException.class);
        assertThatThrownBy(() -> listener.onRequest(record("{\"operation\": \"" + CITIES + "\", \"messageId\": \"m\"}")))
            .isInstanceOf(InvalidMessageException.class).hasMessageContaining("correlationId");
        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void failsWhenTheReplyCannotBeSentSoTheRequestIsHandledAgain() {
        when(kafkaTemplate.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.failedFuture(new KafkaException("Kafka is down")));

        assertThatThrownBy(() -> listener(handler(CITIES, request -> Map.of())).onRequest(request(CITIES)))
            .isInstanceOf(IllegalStateException.class).isNotInstanceOf(InvalidMessageException.class);
    }

    @Test
    void allowsOnlyOneHandlerPerOperation() {
        assertThatThrownBy(() -> listener(handler(CITIES, request -> 1), handler(CITIES, request -> 2)))
            .isInstanceOf(IllegalStateException.class);
    }

    // ---------- Messages without a reply ----------

    @Test
    void anEventIsHandedOverAndNothingGoesToTheReplyTopic() {
        listener().onRequest(request("event.favorited"));

        verify(eventHandler).handle(new PartnerRequest("m-1", "c-1", JSON.readTree("{\"country\": \"VN\"}")));
        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void anEventWithAWrongEnvelopeIsRefusedByItsHandler() {
        listener().onRequest(record("""
            {"schemaVersion": "9.0", "messageId": "m-1", "correlationId": "c-1", "operation": "event.favorited", "data": {"eventId": "e-1"}}"""));

        verify(eventHandler).refuse("c-1", JSON.readTree("{\"eventId\": \"e-1\"}"), new PartnerError(PartnerError.INVALID_REQUEST,
            "The request is not valid", List.of(new PartnerError.Detail("schemaVersion", "Must be 1.0"))));
        verify(eventHandler, never()).handle(any());
        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void anEventThatCannotBeStoredIsHandedInAgain() {
        doThrow(new IllegalStateException("database down")).when(eventHandler).handle(any());

        assertThatThrownBy(() -> listener().onRequest(request("event.favorited"))).hasMessage("database down");
    }
}
