package shrinejar.roomscanner_catalogueservice.partner;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Writes and reads the contract's envelope, the outer JSON every CP message shares. */
@Component
class PartnerMessages implements PartnerReplyWriter {

    static final String SCHEMA_VERSION = "1.0";
    static final String US = "sea:pp";
    static final String CP = "sea:cp";

    private final JsonMapper jsonMapper;

    PartnerMessages(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    String request(String messageId, String correlationId, String operation, Object data) {
        ObjectNode message = envelope(messageId, correlationId, operation);
        message.set("data", jsonMapper.valueToTree(data));
        return message.toString();
    }

    @Override
    public String reply(String correlationId, String operation, Object data) {
        ObjectNode message = envelope(UUID.randomUUID().toString(), correlationId, operation);
        message.set("data", jsonMapper.valueToTree(data));
        message.put("ok", true);
        message.putNull("error");
        return message.toString();
    }

    @Override
    public String errorReply(String correlationId, String operation, PartnerError error) {
        ObjectNode message = envelope(UUID.randomUUID().toString(), correlationId, operation);
        message.putNull("data");
        message.put("ok", false);
        message.set("error", jsonMapper.valueToTree(error));
        return message.toString();
    }

    private ObjectNode envelope(String messageId, String correlationId, String operation) {
        ObjectNode message = jsonMapper.createObjectNode();
        message.put("schemaVersion", SCHEMA_VERSION);
        message.put("messageId", messageId);
        message.put("correlationId", correlationId);
        message.put("operation", operation);
        message.put("source", US);
        message.put("target", CP);
        message.put("sentAt", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString());
        return message;
    }

    /** The message as JSON, or null when it is not a JSON object. */
    JsonNode parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            JsonNode message = jsonMapper.readTree(value);
            return message.isObject() ? message : null;
        } catch (JacksonException ex) {
            return null;
        }
    }

    /** A text field, or null when it is missing, blank or not text. */
    static String text(JsonNode message, String field) {
        JsonNode value = message.get(field);
        return value == null || !value.isString() || value.stringValue().isBlank() ? null : value.stringValue();
    }

    /** CP's error object. Read field by field, so an incomplete one still says that CP refused. */
    static PartnerError error(JsonNode message) {
        JsonNode error = message.path("error");
        List<PartnerError.Detail> details = new ArrayList<>();
        for (JsonNode detail : error.path("details")) {
            details.add(new PartnerError.Detail(text(detail, "field"), text(detail, "issue")));
        }
        String code = text(error, "code");
        String text = text(error, "message");
        return new PartnerError(code == null ? "UNKNOWN" : code, text == null ? "CP gave no reason" : text, details);
    }
}
