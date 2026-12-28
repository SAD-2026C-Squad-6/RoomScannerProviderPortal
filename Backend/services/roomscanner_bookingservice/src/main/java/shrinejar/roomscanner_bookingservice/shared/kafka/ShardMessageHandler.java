package shrinejar.roomscanner_bookingservice.shared.kafka;

/** Handles the messages of one incoming topic, once ShardInbox has received them on their shard's topic. */
public interface ShardMessageHandler {

    /** The topic the messages first came from. */
    String sourceTopic();

    /** The same message can arrive twice, so handling it twice must give the same result. */
    void handle(short shardId, String message);
}
