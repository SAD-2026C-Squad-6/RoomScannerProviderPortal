package shrinejar.roomscanner_catalogueservice.room;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.shared.event.RoomClosedMessage;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomSellableMessage;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;
import shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives Booking and payment's replies about rooms. Each reply is safe to repeat: a duplicate or late one changes
 * nothing (see RoomLifecycleApi). A reply that can never be applied goes to the dead-letter topic, so it can be
 * replayed once the cause is fixed instead of being lost.
 */
@Component
class BookingReplyListener {

    static final String CORRELATION_HEADER = "correlationId";

    private final RoomLifecycleApi roomLifecycleApi;
    private final JsonMapper jsonMapper;

    BookingReplyListener(RoomLifecycleApi roomLifecycleApi, JsonMapper jsonMapper) {
        this.roomLifecycleApi = roomLifecycleApi;
        this.jsonMapper = jsonMapper;
    }

    // idIsGroup: the id would become the consumer group, which kafka-setup does not allow
    @KafkaListener(id = "room-sellable", idIsGroup = false, topics = Topics.ROOM_SELLABLE)
    void onRoomSellable(ConsumerRecord<String, String> record) {
        JsonNode reply = parse(record.value());
        try (Correlation.Scope scope = Correlation.open(correlationId(record, reply))) {
            roomLifecycleApi.onRoomSellable(roomSellable(reply));
        }
    }

    @KafkaListener(id = "room-closed", idIsGroup = false, topics = Topics.ROOM_CLOSED)
    void onRoomClosed(ConsumerRecord<String, String> record) {
        JsonNode reply = parse(record.value());
        try (Correlation.Scope scope = Correlation.open(correlationId(record, reply))) {
            roomLifecycleApi.onRoomClosed(roomClosed(reply));
        }
    }

    /** B2: "accepted" must be there, as a missing one would turn a refusal into an activation or the other way. */
    private static RoomSellableMessage roomSellable(JsonNode reply) {
        UUID roomId = uuid(reply, "roomId");
        JsonNode accepted = reply.get("accepted");
        if (accepted == null || !accepted.isBoolean()) {
            throw new InvalidMessageException("room.sellable needs \"accepted\": true or false");
        }
        return new RoomSellableMessage(roomId, accepted.booleanValue(), text(reply, "reason"));
    }

    /** B3: the requestId ties the reply to the room's open archive request; a stale one changes nothing. */
    private static RoomClosedMessage roomClosed(JsonNode reply) {
        UUID roomId = uuid(reply, "roomId");
        UUID requestId = uuid(reply, "requestId");
        String closedAt = text(reply, "closedAt");
        try {
            return new RoomClosedMessage(roomId, requestId, closedAt == null ? null : OffsetDateTime.parse(closedAt));
        } catch (DateTimeParseException ex) {
            throw new InvalidMessageException("closedAt must be an ISO-8601 time, e.g. 2026-12-17T09:00:00Z");
        }
    }

    private JsonNode parse(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidMessageException("The message has no body");
        }
        try {
            JsonNode reply = jsonMapper.readTree(value);
            if (!reply.isObject()) {
                throw new InvalidMessageException("The message is not a JSON object");
            }
            return reply;
        } catch (JacksonException ex) {
            throw new InvalidMessageException("The message is not JSON", ex);
        }
    }

    private static UUID uuid(JsonNode reply, String field) {
        try {
            return UUID.fromString(text(reply, field));
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new InvalidMessageException(field + " must be a UUID");
        }
    }

    private static String text(JsonNode reply, String field) {
        JsonNode value = reply.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    // Booking's correlationId header if any, else the reply's eventId, else the roomId the message is keyed by
    private static String correlationId(ConsumerRecord<String, String> record, JsonNode reply) {
        Header header = record.headers().lastHeader(CORRELATION_HEADER);
        if (header != null) {
            return new String(header.value(), StandardCharsets.UTF_8);
        }
        String eventId = text(reply, "eventId");
        return eventId != null ? eventId : record.key();
    }
}
