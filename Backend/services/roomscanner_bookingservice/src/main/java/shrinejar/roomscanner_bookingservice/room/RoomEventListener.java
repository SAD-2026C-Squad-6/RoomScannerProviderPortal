package shrinejar.roomscanner_bookingservice.room;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.room.dto.RoomCreatedMessage;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.kafka.ShardForwarder;
import shrinejar.roomscanner_bookingservice.shared.kafka.ShardMessageHandler;

/**
 * Receives the Catalogue's room events. Each one is checked, passed on to its provider's shard and then handled there.
 * A failure goes to the error handler in KafkaListenerConfig.
 */
@Component
class RoomEventListener implements ShardMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(RoomEventListener.class);

    private final RoomEventReader roomEventReader;
    private final RoomService roomService;
    private final ShardForwarder shardForwarder;

    RoomEventListener(RoomEventReader roomEventReader, RoomService roomService, ShardForwarder shardForwarder) {
        this.roomEventReader = roomEventReader;
        this.roomService = roomService;
        this.shardForwarder = shardForwarder;
    }

    // idIsGroup: the id would become the consumer group, which kafka-setup does not allow
    @KafkaListener(id = "room-events", idIsGroup = false, topics = Topics.ROOM_EVENTS)
    void onRoomEvent(ConsumerRecord<String, String> record) {
        String type = roomEventReader.readType(record.value());
        if (!RoomCreatedMessage.TYPE.equals(type)) {
            // room.archive-requested is not handled yet. The Catalogue asks again until it gets an answer, so none is lost
            log.info("Skipped {} for room {}", type, record.key());
            return;
        }
        RoomCreatedMessage event = roomEventReader.readRoomCreated(record.value());
        shardForwarder.forward(record, ShardRouter.getDestinationShard(event.providerId()));
    }

    @Override
    public String sourceTopic() {
        return Topics.ROOM_EVENTS;
    }

    // Only room.created gets this far
    @Override
    public void handle(short shardId, String message) {
        roomService.putOnSale(shardId, roomEventReader.readRoomCreated(message));
    }
}
