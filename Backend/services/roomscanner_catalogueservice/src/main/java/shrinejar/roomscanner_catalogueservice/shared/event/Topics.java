package shrinejar.roomscanner_catalogueservice.shared.event;

/**
 * Kafka topics this service publishes to. Provider Portal topics start with "provider." and must be listed
 * in kafka-setup (Backend/services/docker-compose.yml), because Kafka does not create topics by itself.
 */
public final class Topics {

    /**
     * Room lifecycle events to Booking and payment: room.created and room.archive-requested share this
     * topic, keyed by roomId, so Booking always sees a room's events in order (guide, risk R4).
     */
    public static final String ROOM_EVENTS = "provider.catalogue.room-events";

    private Topics() {}
}
