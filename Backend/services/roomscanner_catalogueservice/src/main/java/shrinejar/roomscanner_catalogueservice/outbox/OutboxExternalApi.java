package shrinejar.roomscanner_catalogueservice.outbox;

/**
 * Records an event to publish to Kafka. Call it inside the same @Transactional method as the
 * change it describes, so the event is saved only if the change is. The outbox relay (CAT-18)
 * publishes saved events once Kafka is available.
 */
public interface OutboxExternalApi {

    void record(String topic, String key, Object payload);
}
