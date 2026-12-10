package shrinejar.roomscanner_catalogueservice.shared.event;

/** Kafka topic names this service publishes to. Agree any change with the consuming service. */
public final class Topics {

    /** Room created or changed, consumed by the Booking and Payment Service to keep its Room Copy. */
    public static final String ROOM_CHANGED = "listing.room-changed";

    private Topics() {}
}
