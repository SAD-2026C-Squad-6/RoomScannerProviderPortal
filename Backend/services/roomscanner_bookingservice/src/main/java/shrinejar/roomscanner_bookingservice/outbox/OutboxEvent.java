package shrinejar.roomscanner_bookingservice.outbox;

import java.util.UUID;

/** A saved event that is still to be sent. The payload is the JSON message, with its eventId added. */
record OutboxEvent(
    UUID eventId,
    String topic,
    String key,
    String payload) {}
