package shrinejar.roomscanner_bookingservice.room;

import java.time.ZoneId;

import org.springframework.stereotype.Component;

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
        RoomCreatedMessage event;
        try {
            event = jsonMapper.treeToValue(parse(message), RoomCreatedMessage.class);
        } catch (JacksonException ex) {
            throw new InvalidMessageException("A field of room.created has the wrong type", ex);
        }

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
