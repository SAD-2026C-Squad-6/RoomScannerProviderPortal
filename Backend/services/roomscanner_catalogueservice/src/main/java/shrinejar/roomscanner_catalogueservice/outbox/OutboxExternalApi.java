package shrinejar.roomscanner_catalogueservice.outbox;

/**
 * Records an event to publish to Kafka. Call it inside the same @Transactional method as the
 * change it describes, so the event is saved only if the change is. {@link OutboxRelay} then publishes it
 * and adds its eventId to the message.
 */
public interface OutboxExternalApi {

    void record(String topic, String key, Object payload);

    /** Records a complete message, e.g. one in CP's envelope. It goes out as it is, without an eventId of ours. */
    void recordMessage(String topic, String key, String message);
}
