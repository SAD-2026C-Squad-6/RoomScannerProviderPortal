package shrinejar.roomscanner_catalogueservice.eventpicks.dto;

import java.util.List;

import tools.jackson.databind.JsonNode;

/**
 * What {@code event.notification} tells CP about a favourited event.
 *
 * @param event CP's own event details, unchanged
 * @param providers at most two, the best rated first; empty when no provider is in the city
 * @param searchPath CP's search page for the city
 */
public record EventNotification(
    String eventId,
    String cityId,
    JsonNode event,
    List<EventPick> providers,
    String searchPath) {}
