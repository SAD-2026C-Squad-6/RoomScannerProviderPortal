package shrinejar.roomscanner_bookingservice.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;

import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The same request twice gets the same reply, and its work is done once. */
class PartnerDatabaseTest extends DatabaseTest {

    private static final short SHARD = 1;

    @Autowired
    private PartnerRequestService partnerRequestService;

    @Autowired
    private JsonMapper jsonMapper;

    private final String messageId = UUID.randomUUID().toString();
    private UUID roomId;

    // The work is saving a room, so a test can count how often it was done
    private PartnerRequestHandler handler(Supplier<Object> answer) {
        return new PartnerRequestHandler() {
            @Override
            public String operation() {
                return "test.save";
            }

            @Override
            public short shardOf(JsonNode data) {
                return SHARD;
            }

            @Override
            public Object handle(short shardId, PartnerRequest request) {
                roomId = saveRoom(shardId, PROVIDER_ON_SHARD_1, 1, null);
                return answer.get();
            }
        };
    }

    private static PartnerRequestHandler read(Supplier<Object> answer) {
        return new PartnerRequestHandler() {
            @Override
            public String operation() {
                return "test.read";
            }

            @Override
            public short shardOf(JsonNode data) {
                return SHARD;
            }

            @Override
            public boolean isRead() {
                return true;
            }

            @Override
            public Object handle(short shardId, PartnerRequest request) {
                return answer.get();
            }
        };
    }

    private String request(String guest) {
        return """
            {"schemaVersion": "1.0", "messageId": "%s", "correlationId": "c-1", "operation": "test.save", "data": {"guest": "%s"}}"""
            .formatted(messageId, guest);
    }

    private JsonNode answer(PartnerRequestHandler handler, String message) {
        return jsonMapper.readTree(partnerRequestService.answer(SHARD, handler, message));
    }

    private long savedRooms() {
        return db(SHARD).sql("SELECT count(*) FROM room").query(Long.class).single();
    }

    @Test
    void theSameRequestAgainGetsTheVerySameReplyWithoutDoingTheWorkAgain() {
        PartnerRequestHandler handler = handler(() -> Map.of("roomId", roomId));

        String first = partnerRequestService.answer(SHARD, handler, request("Lan"));
        long saved = savedRooms();
        String again = partnerRequestService.answer(SHARD, handler, request("Lan"));

        JsonNode reply = jsonMapper.readTree(first);
        assertThat(reply.get("ok").booleanValue()).isTrue();
        assertThat(reply.get("data").get("roomId").stringValue()).isEqualTo(roomId.toString());
        assertThat(reply.get("error").isNull()).isTrue();
        assertThat(reply.get("correlationId").stringValue()).isEqualTo("c-1");
        assertThat(again).isEqualTo(first);
        assertThat(savedRooms()).isEqualTo(saved);
    }

    @Test
    void aMessageIdUsedAgainForAnotherRequestIsRefused() {
        PartnerRequestHandler handler = handler(() -> Map.of("roomId", roomId));
        String first = partnerRequestService.answer(SHARD, handler, request("Lan"));

        JsonNode reply = answer(handler, request("Minh"));

        assertThat(reply.get("ok").booleanValue()).isFalse();
        assertThat(reply.get("data").isNull()).isTrue();
        assertThat(reply.get("error").get("code").stringValue()).isEqualTo("INVALID_REQUEST");
        assertThat(reply.get("error").get("details").get(0).get("field").stringValue()).isEqualTo("messageId");
        assertThat(partnerRequestService.answer(SHARD, handler, request("Lan"))).isEqualTo(first);
    }

    @Test
    void aRefusalUndoesTheWorkAndIsRepeatedToo() {
        long saved = savedRooms();
        PartnerRequestHandler refusing = handler(() -> {
            throw new PartnerException(PartnerError.SOLD_OUT, "No room is free");
        });

        String refusal = partnerRequestService.answer(SHARD, refusing, request("Lan"));

        assertThat(jsonMapper.readTree(refusal).get("error").get("code").stringValue()).isEqualTo("SOLD_OUT");
        assertThat(savedRooms()).isEqualTo(saved);
        // Asked again when a room would be free: still the first reply
        assertThat(partnerRequestService.answer(SHARD, handler(() -> Map.of()), request("Lan"))).isEqualTo(refusal);
    }

    @Test
    void theSameReadAgainShowsHowThingsAreNowAndNothingIsSaved() {
        JsonNode refusal = answer(read(() -> {
            throw new PartnerException(PartnerError.NOT_FOUND, "Not there yet");
        }), request("Lan"));

        assertThat(refusal.get("error").get("code").stringValue()).isEqualTo("NOT_FOUND");
        assertThat(answer(read(() -> Map.of("free", 2)), request("Lan")).get("data").get("free").intValue()).isEqualTo(2);
        assertThat(answer(read(() -> Map.of("free", 1)), request("Lan")).get("data").get("free").intValue()).isEqualTo(1);
        assertThat(db(SHARD).sql("SELECT count(*) FROM processed_request WHERE message_id = :messageId")
            .param("messageId", messageId).query(Long.class).single()).isZero();
    }

    @Test
    void afterAFaultOfOursTheSameRequestCanStillSucceed() {
        long saved = savedRooms();
        JsonNode fault = answer(handler(() -> {
            throw new IllegalStateException("secret detail");
        }), request("Lan"));

        assertThat(fault.get("error").get("code").stringValue()).isEqualTo("INTERNAL");
        assertThat(fault.toString()).doesNotContain("secret detail");
        assertThat(savedRooms()).isEqualTo(saved);
        assertThat(answer(handler(() -> Map.of()), request("Lan")).get("ok").booleanValue()).isTrue();
    }

    @Test
    void whileTheDatabaseIsDownTheRequestWaitsInsteadOfBeingRefused() {
        PartnerRequestHandler handler = handler(() -> {
            throw new DataAccessResourceFailureException("shard down");
        });

        assertThatThrownBy(() -> partnerRequestService.answer(SHARD, handler, request("Lan")))
            .isInstanceOf(DataAccessResourceFailureException.class);
    }

    @Test
    void refusesARequestWithoutAMessageIdOrInAnotherVersion() {
        PartnerRequestHandler handler = handler(() -> Map.of());

        assertThat(answer(handler, "{\"schemaVersion\": \"1.0\", \"correlationId\": \"c-1\", \"operation\": \"test.save\"}")
            .get("error").get("details").get(0).get("field").stringValue()).isEqualTo("messageId");
        assertThat(answer(handler, request("Lan").replace("1.0", "2.0"))
            .get("error").get("details").get(0).get("field").stringValue()).isEqualTo("schemaVersion");
    }
}
