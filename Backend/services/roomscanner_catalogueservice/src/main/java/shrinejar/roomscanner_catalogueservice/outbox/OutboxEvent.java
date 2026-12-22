package shrinejar.roomscanner_catalogueservice.outbox;

import java.util.UUID;

/** A saved event that is still to be published. The payload is the JSON message, with its eventId added. */
record OutboxEvent(
    UUID eventId,
    String topic,
    String key,
    String payload) {}
