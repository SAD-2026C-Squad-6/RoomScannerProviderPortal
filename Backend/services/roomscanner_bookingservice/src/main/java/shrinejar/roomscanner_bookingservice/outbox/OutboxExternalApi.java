package shrinejar.roomscanner_bookingservice.outbox;

/**
 * Saves an event to send to Kafka. Call it inside the transaction, on the same shard, of the change the event tells
 * about, so the event is saved only if the change is. OutboxRelay then sends it and adds its eventId to the message.
 */
public interface OutboxExternalApi {

    void record(short shardId, String topic, String key, Object payload);
}
