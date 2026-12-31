package shrinejar.roomscanner_bookingservice.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What counts as the same request: its operation and data, not the rest of the message. */
@ExtendWith(MockitoExtension.class)
class PartnerRequestServiceTest {

    private static final short SHARD = 1;

    @Mock
    private ProcessedRequestRepository processedRequestRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Captor
    private ArgumentCaptor<String> bodyHash;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private PartnerRequestService partnerRequestService;
    private String firstReply;

    // Lan's request is answered, and the repository finds it from then on
    @BeforeEach
    void answerTheFirstRequest() {
        partnerRequestService = new PartnerRequestService(processedRequestRepository, new PartnerMessages(jsonMapper),
            Map.of(SHARD, transactionManager));
        firstReply = answer("test.save", "Lan", "2026-12-28T03:00:00Z");
        verify(processedRequestRepository).insert(eq(SHARD), eq("m-1"), bodyHash.capture(), eq(firstReply));
        when(processedRequestRepository.find(SHARD, "m-1"))
            .thenReturn(Optional.of(new ProcessedRequest(bodyHash.getValue(), firstReply)));
    }

    private String answer(String operation, String guest, String sentAt) {
        return partnerRequestService.answer(SHARD, handler(operation), """
            {"schemaVersion": "1.0", "messageId": "m-1", "correlationId": "c-1", "operation": "%s", "sentAt": "%s",
             "data": {"guest": "%s"}}""".formatted(operation, sentAt, guest));
    }

    private static PartnerRequestHandler handler(String operation) {
        return new PartnerRequestHandler() {
            @Override
            public String operation() {
                return operation;
            }

            @Override
            public UUID providerOf(JsonNode data) {
                throw new UnsupportedOperationException("PartnerRequestListener calls it");
            }

            @Override
            public Object handle(short shardId, PartnerRequest request) {
                return Map.of();
            }
        };
    }

    private void assertRefused(String reply) {
        JsonNode error = jsonMapper.readTree(reply).get("error");
        assertThat(error.get("code").stringValue()).isEqualTo("INVALID_REQUEST");
        assertThat(error.get("details").get(0).get("field").stringValue()).isEqualTo("messageId");
    }

    @Test
    void aResendWithANewSentAtGetsTheSavedReply() {
        assertThat(answer("test.save", "Lan", "2026-12-28T03:00:05Z")).isEqualTo(firstReply);
    }

    @Test
    void theSameMessageIdWithOtherDataIsRefused() {
        assertRefused(answer("test.save", "Minh", "2026-12-28T03:00:00Z"));
    }

    @Test
    void theSameMessageIdForAnotherOperationIsRefused() {
        assertRefused(answer("test.other", "Lan", "2026-12-28T03:00:00Z"));
    }
}
