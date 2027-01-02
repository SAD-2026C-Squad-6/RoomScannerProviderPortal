package shrinejar.roomscanner_bookingservice.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;

import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.kafka.InvalidMessageException;
import shrinejar.roomscanner_bookingservice.shared.kafka.ShardForwarder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** CP's requests go to their provider's shard, and every one Booking owns gets a reply. */
@ExtendWith(MockitoExtension.class)
class PartnerRequestListenerTest {

    private static final String PROVIDER_ON_SHARD_1 = "7e9b81f4-2b89-4888-acc1-923a5d5261b2";

    @Mock
    private PartnerRequestService partnerRequestService;

    @Mock
    private ShardForwarder shardForwarder;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Captor
    private ArgumentCaptor<ProducerRecord<String, String>> sent;

    private final PartnerRequestHandler handler = new PartnerRequestHandler() {
        @Override
        public String operation() {
            return "test.echo";
        }

        @Override
        public short shardOf(JsonNode data) {
            if (!data.path("providerId").isString()) {
                throw new PartnerException(PartnerError.INVALID_REQUEST, "providerId is required");
            }
            return ShardRouter.getDestinationShard(UUID.fromString(data.get("providerId").stringValue()));
        }

        @Override
        public Object handle(short shardId, PartnerRequest request) {
            throw new UnsupportedOperationException("PartnerRequestService calls it");
        }
    };

    private PartnerRequestListener listener() {
        return new PartnerRequestListener(List.of(handler), partnerRequestService, shardForwarder, kafkaTemplate,
            new PartnerMessages(JsonMapper.builder().build()));
    }

    private static ConsumerRecord<String, String> request(String operation, String data) {
        return new ConsumerRecord<>("pp.requests", 0, 0L, "key", """
            {"schemaVersion": "1.0", "messageId": "m-1", "correlationId": "c-1", "operation": "%s", "data": %s}"""
            .formatted(operation, data));
    }

    @Test
    void passesARequestOnToItsProvidersShard() {
        ConsumerRecord<String, String> request = request("test.echo", "{\"providerId\": \"" + PROVIDER_ON_SHARD_1 + "\"}");

        listener().onRequest(request);

        verify(shardForwarder).forward(request, (short) 1);
    }

    @Test
    void aRequestWithoutAProviderStillGetsItsRefusalFromAShard() {
        ConsumerRecord<String, String> request = request("test.echo", "{}");

        listener().onRequest(request);

        verify(shardForwarder).forward(request, (short) 0);
    }

    @Test
    void leavesTheCataloguesRequestsAlone() {
        listener().onRequest(request("catalogue.search", "{}"));

        verifyNoInteractions(shardForwarder, partnerRequestService, kafkaTemplate);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not JSON", "[]", "{\"correlationId\": \"c-1\"}", "{\"operation\": \"test.echo\"}"})
    void aMessageThatCannotBeAnsweredIsSetAside(String value) {
        assertThatThrownBy(() -> listener().onRequest(new ConsumerRecord<>("pp.requests", 0, 0L, "key", value)))
            .isInstanceOf(InvalidMessageException.class);
        verifyNoInteractions(shardForwarder);
    }

    @Test
    void sendsTheReplyWithTheCorrelationIdAsKey() {
        String message = request("test.echo", "{}").value();
        when(partnerRequestService.answer((short) 1, handler, message)).thenReturn("the reply");
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));

        listener().handle((short) 1, message);

        verify(kafkaTemplate).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo("pp.responses");
        assertThat(sent.getValue().key()).isEqualTo("c-1");
        assertThat(sent.getValue().value()).isEqualTo("the reply");
        assertThat(new String(sent.getValue().headers().lastHeader("correlationId").value())).isEqualTo("c-1");
    }

    @Test
    void aReplyThatCannotBeSentFailsSoTheRequestIsHandledAgain() {
        when(partnerRequestService.answer(anyShort(), any(), any())).thenReturn("the reply");
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.failedFuture(new KafkaException("no broker")));

        assertThatThrownBy(() -> listener().handle((short) 1, request("test.echo", "{}").value()))
            .isInstanceOf(IllegalStateException.class);
    }
}
