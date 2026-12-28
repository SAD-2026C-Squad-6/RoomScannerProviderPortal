package shrinejar.roomscanner_catalogueservice.eventpicks.dto;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/** A stored {@code event.favorited} whose turn it is. "attempts" counts this one too. */
public record FavouritedEvent(
    String messageId,
    String correlationId,
    JsonNode data,
    int attempts,
    OffsetDateTime receivedAt) {

    public String eventId() {
        return data.get("eventId").stringValue();
    }

    public String cityId() {
        return data.get("cityId").stringValue();
    }
}
