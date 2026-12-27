package shrinejar.roomscanner_catalogueservice.shared.event;

/**
 * Kafka topics this service publishes to or reads. Provider Portal topics start with "provider." and must be
 * listed in kafka-setup (Backend/services/docker/kafka), because Kafka does not create topics by itself.
 */
public final class Topics {

    /**
     * Room lifecycle events to Booking and payment: room.created and room.archive-requested share this
     * topic, keyed by roomId, so Booking always sees a room's events in order (guide, risk R4).
     */
    public static final String ROOM_EVENTS = "provider.catalogue.room-events";

    /** From Booking and payment (B2): its answer to room.created. Keyed by roomId. */
    public static final String ROOM_SELLABLE = "provider.room.sellable";

    /** From Booking and payment (B3): its answer to room.archive-requested. Keyed by roomId. */
    public static final String ROOM_CLOSED = "provider.room.closed";

    /** From the Account Service (B1): a provider's public profile changed. Keyed by providerId. */
    public static final String PROFILE_CHANGED = "provider.profile-changed";

    /**
     * Messages this service received but could not handle after its retries (S6). Each keeps its original topic,
     * key and value, with the cause in its headers, so it can be replayed once the cause is fixed.
     */
    public static final String DEAD_LETTER = "provider.catalogue.dead-letter";

    private Topics() {}
}
