package shrinejar.roomscanner_bookingservice.room;

import java.time.ZoneId;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.room.dto.RoomArchiveRequestedMessage;
import shrinejar.roomscanner_bookingservice.room.dto.RoomCreatedMessage;
import shrinejar.roomscanner_bookingservice.shared.kafka.InvalidMessageException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the Catalogue's room events. One that can never be handled is refused with InvalidMessageException. */
@Component
class RoomEventReader {

    private final JsonMapper jsonMapper;

    RoomEventReader(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /** Which event it is, e.g. room.created. */
    String readType(String message) {
        JsonNode type = parse(message).get("type");
        if (type == null || !type.isString()) {
            throw new InvalidMessageException("type is missing");
        }
        return type.asString();
    }

    RoomCreatedMessage readRoomCreated(String message) {
        RoomCreatedMessage event = read(message, RoomCreatedMessage.TYPE, RoomCreatedMessage.class);


        require("roomId", event.roomId());
        require("providerId", event.providerId());
        require("branchId", event.branchId());
        require("timeZone", event.timeZone());
        require("nightlyPrice", event.nightlyPrice());
        require("currency", event.currency());
        require("startingQuantity", event.startingQuantity());
        require("occurredAt", event.occurredAt());
        // The rules about dates, such as the last day to cancel, need a zone Java knows
        if (!ZoneId.getAvailableZoneIds().contains(event.timeZone())) {
            throw new InvalidMessageException("Unknown timeZone " + event.timeZone());
        }
        return event;
    }

    RoomArchiveRequestedMessage readArchiveRequested(String message) {
        RoomArchiveRequestedMessage event = read(message, RoomArchiveRequestedMessage.TYPE, RoomArchiveRequestedMessage.class);
        require("roomId", event.roomId());
        require("providerId", event.providerId());
        require("requestId", event.requestId());
        return event;
    }

    private <T> T read(String message, String type, Class<T> as) {
        try {
            return jsonMapper.treeToValue(parse(message), as);
        } catch (JacksonException ex) {
            throw new InvalidMessageException("A field of " + type + " has the wrong type", ex);
        }
    }

    private JsonNode parse(String message) {
        if (message == null || message.isBlank()) {
            throw new InvalidMessageException("The message has no body");
        }
        try {
            JsonNode event = jsonMapper.readTree(message);
            if (!event.isObject()) {
                throw new InvalidMessageException("The message is not a JSON object");
            }
            return event;
        } catch (JacksonException ex) {
            throw new InvalidMessageException("The message is not JSON", ex);
        }
    }

    private static void require(String field, Object value) {
        if (value == null) {
            throw new InvalidMessageException(field + " is missing");
        }
    }
}
