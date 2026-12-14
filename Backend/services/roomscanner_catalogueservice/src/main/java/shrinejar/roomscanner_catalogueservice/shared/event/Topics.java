package shrinejar.roomscanner_catalogueservice.shared.event;

/**
 * Kafka topics this service publishes to. Names are Proposed (development guide) and must be agreed
 * with the consuming team before the API contract freezes; changing one here changes every publisher.
 */
public final class Topics {

    /**
     * Room lifecycle events to Booking and payment: room.created and room.archive-requested share this
     * topic, keyed by roomId, so Booking always sees a room's events in order (guide, risk R4).
     */
    public static final String ROOM_EVENTS = "catalogue.room-events";

    private Topics() {}
}
