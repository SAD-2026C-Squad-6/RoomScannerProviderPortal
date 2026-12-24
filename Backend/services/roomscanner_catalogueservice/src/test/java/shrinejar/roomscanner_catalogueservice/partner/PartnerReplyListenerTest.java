package shrinejar.roomscanner_catalogueservice.partner;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class PartnerReplyListenerTest {

    @Mock
    private KafkaPartnerClient partnerClient;

    private PartnerReplyListener listener;

    @BeforeEach
    void setUp() {
        listener = new PartnerReplyListener(partnerClient, new PartnerMessages(JsonMapper.builder().build()));
    }

    private void receive(String value) {
        listener.onReply(new ConsumerRecord<>("cp.responses", 0, 0L, "key", value));
    }

    @Test
    void handsTheReplyOverByItsCorrelationId() {
        receive("{\"correlationId\": \"c-1\", \"ok\": true, \"data\": {}}");

        verify(partnerClient).accept(eq("c-1"), any());
    }

    @Test
    void ignoresAReplyItCannotRead() {
        receive("{not json");
        receive(null);
        receive("[]");
        receive("{\"ok\": true}");
        receive("{\"correlationId\": \"c-1\", \"ok\": \"yes\"}");

        verifyNoInteractions(partnerClient);
    }
}
