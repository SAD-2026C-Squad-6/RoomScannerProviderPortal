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

    /** To the Catalogue: the answer to room.archive-requested. Keyed by roomId. */
    public static final String ROOM_CLOSED = "provider.room.closed";

    /** From the Customer Portal: its requests to us, the Catalogue's too. */
    public static final String PARTNER_REQUESTS = "pp.requests";

    /** To the Customer Portal: our replies. Keyed by correlationId. */
    public static final String PARTNER_REPLIES = "pp.responses";

    /** To the Customer Portal: what became of its orders. Keyed by cpOrderId. */
    public static final String BOOKING_OUTCOMES = "booking.outcome";

    /** To the Customer Portal: where a customer's money is on its way back. Keyed by cpOrderId. */
    public static final String PAYOUT_STATUS = "payout.status";

    /** From the Customer Portal: its answers to us, the Catalogue's too. Keyed by correlationId. */
    public static final String PARTNER_ANSWERS = "cp.responses";

    /** Booking's own topics, one per shard (see ShardForwarder). */
    public static final String SHARD_0 = "provider.booking.shard-0";
    public static final String SHARD_1 = "provider.booking.shard-1";

    /** Messages this service received but could not handle. Each keeps its key and value, with the error in its headers. */
    public static final String DEAD_LETTER = "provider.booking.dead-letter";

    private Topics() {}
}
