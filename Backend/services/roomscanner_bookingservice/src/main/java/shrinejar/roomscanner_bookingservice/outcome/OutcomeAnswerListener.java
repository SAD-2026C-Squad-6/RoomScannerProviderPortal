package shrinejar.roomscanner_bookingservice.outcome;

import java.time.Clock;
import java.util.Map;
import java.util.Set;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.outcome.dto.OutcomeRecordMessage;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import shrinejar.roomscanner_bookingservice.shared.kafka.ShardForwarder;
import shrinejar.roomscanner_bookingservice.shared.kafka.ShardMessageHandler;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionLog;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives CP's answers to the outcomes, of bookings and of returns, passes each on to its shard and there stops the sending. An answer that makes
 * no sense is ignored, not set aside: the message is simply sent again, and in the end a person is told.
 */
@Component
class OutcomeAnswerListener implements ShardMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(OutcomeAnswerListener.class);

    private static final Set<String> OUR_OPERATIONS =
        Set.of(OutcomeRecordMessage.BOOKING_OPERATION, OutcomeRecordMessage.PAYOUT_OPERATION);

    // The contract's errors for an outcome. Sending the same message again cannot help with these
    private static final Set<String> FINAL_ERRORS = Set.of("INVALID_REQUEST", "NOT_FOUND");

    private final OutcomeRepository outcomeRepository;
    private final ShardForwarder shardForwarder;
    private final AttentionLog attentionLog;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    OutcomeAnswerListener(
        OutcomeRepository outcomeRepository,
        ShardForwarder shardForwarder,
        AttentionLog attentionLog,
        JsonMapper jsonMapper,
        Clock clock
    ) {
        this.outcomeRepository = outcomeRepository;
        this.shardForwarder = shardForwarder;
        this.attentionLog = attentionLog;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    // idIsGroup: the id would become the consumer group, which kafka-setup does not allow
    @KafkaListener(id = "partner-answers", idIsGroup = false, topics = Topics.PARTNER_ANSWERS)
    void onAnswer(ConsumerRecord<String, String> record) {
        JsonNode answer = parse(record.value());
        if (!OUR_OPERATIONS.contains(answer.path("operation").asString(""))) {
            log.debug("Left offset {} for another service", record.offset());   // the Catalogue's answers come here too
            return;
        }
        short shardId;
        try {
            shardId = ShardedId.valueOf(answer.path("correlationId").asString("")).shardId();
        } catch (IllegalArgumentException ex) {
            log.warn("Ignored an answer from CP whose correlationId is not ours: offset {}", record.offset());
            return;
        }
        shardForwarder.forward(record, shardId);
    }

    @Override
    public String sourceTopic() {
        return Topics.PARTNER_ANSWERS;
    }

    // Only an answer to an outcome of this shard gets this far
    @Override
    public void handle(short shardId, String message) {
        JsonNode answer = parse(message);
        String outcomeId = answer.path("correlationId").asString();
        if (answer.path("ok").asBoolean(false) && answer.path("data").path("recorded").asBoolean(false)) {
            if (outcomeRepository.confirm(shardId, outcomeId, clock.instant())) {
                log.info("CP confirmed outcome {}", outcomeId);
            }
            return;
        }

        JsonNode error = answer.path("error");
        String code = error.path("code").asString("no error code");
        if (!FINAL_ERRORS.contains(code)) {
            log.warn("CP did not record outcome {}, will send it again: {}", outcomeId, code);
            return;
        }
        String failure = "CP refused it: " + code + " " + error.path("message").asString("") + " " + error.path("details");
        if (outcomeRepository.stop(shardId, outcomeId, failure)) {
            attentionLog.raise(AttentionCode.OUTCOME_NOT_CONFIRMED, Map.of("outcomeId", outcomeId, "error", failure));
        }
    }

    private JsonNode parse(String value) {
        try {
            return value == null ? jsonMapper.missingNode() : jsonMapper.readTree(value);
        } catch (JacksonException ex) {
            return jsonMapper.missingNode();
        }
    }
}
