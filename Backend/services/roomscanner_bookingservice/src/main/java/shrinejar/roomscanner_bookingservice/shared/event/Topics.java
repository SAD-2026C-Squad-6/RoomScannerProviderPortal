package shrinejar.roomscanner_bookingservice.shared.event;

/**
 * Kafka topics this service sends to or reads. Each must be listed in kafka-setup (Backend/services/docker/kafka),
 * because Kafka does not create topics by itself.
 */
public final class Topics {

    /** From the Catalogue: room.created and room.archive-requested. Keyed by roomId. */
    public static final String ROOM_EVENTS = "provider.catalogue.room-events";

    /** To the Catalogue: the answer to room.created. Keyed by roomId. */
    public static final String ROOM_SELLABLE = "provider.room.sellable";

    /** Booking's own topics, one per shard (see ShardForwarder). */
    public static final String SHARD_0 = "provider.booking.shard-0";
    public static final String SHARD_1 = "provider.booking.shard-1";

    /** Messages this service received but could not handle. Each keeps its key and value, with the error in its headers. */
    public static final String DEAD_LETTER = "provider.booking.dead-letter";

    private Topics() {}
}
