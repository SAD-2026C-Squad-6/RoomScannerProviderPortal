package shrinejar.roomscanner_bookingservice.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Both ways to answer with an error: CP sees no difference, but only one of them keeps the work. */
@ExtendWith(MockitoExtension.class)
class PartnerErrorReplyTest {

    private static final short SHARD = 1;
    private static final PartnerError SOLD_OUT = new PartnerError("SOLD_OUT", "No rooms left", List.of());

    @Mock
    private ProcessedRequestRepository processedRequestRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private void answeredWithTheError(Supplier<Object> work) {
        PartnerRequestHandler handler = new PartnerRequestHandler() {
            @Override
            public String operation() {
                return "test.save";
            }

            @Override
            public short shardOf(JsonNode data) {
                throw new UnsupportedOperationException("PartnerRequestListener calls it");
            }

            @Override
            public Object handle(short shardId, PartnerRequest request) {
                return work.get();
            }
        };
        String reply = new PartnerRequestService(processedRequestRepository, new PartnerMessages(jsonMapper), Map.of(SHARD, transactionManager))
            .answer(SHARD, handler, "{\"schemaVersion\": \"1.0\", \"messageId\": \"m-1\", \"correlationId\": \"c-1\", \"operation\": \"test.save\", \"data\": {}}");

        assertThat(jsonMapper.readTree(reply).get("ok").booleanValue()).isFalse();
        assertThat(jsonMapper.readTree(reply).get("error").get("code").stringValue()).isEqualTo("SOLD_OUT");
        verify(processedRequestRepository).insert(eq(SHARD), eq("m-1"), any(), eq(reply));
    }

    @Test
    void aReturnedErrorKeepsTheWork() {
        answeredWithTheError(() -> SOLD_OUT);

        verify(transactionManager).commit(any());
        verify(transactionManager, never()).rollback(any());
    }

    @Test
    void aThrownErrorUndoesIt() {
        answeredWithTheError(() -> {
            throw new PartnerException(SOLD_OUT);
        });

        verify(transactionManager).rollback(any());
        verify(transactionManager, never()).commit(any());
    }
}
