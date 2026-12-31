package shrinejar.roomscanner_bookingservice.room;

import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.room.dto.RoomArchiveRequestedMessage;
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
        UUID providerId = switch (type) {
            case RoomCreatedMessage.TYPE -> roomEventReader.readRoomCreated(record.value()).providerId();
            case RoomArchiveRequestedMessage.TYPE -> roomEventReader.readArchiveRequested(record.value()).providerId();
            default -> null;
        };
        if (providerId == null) {
            log.info("Skipped {} for room {}", type, record.key());
            return;
        }

        shardForwarder.forward(record, ShardRouter.getDestinationShard(providerId));
    }

    @Override
    public String sourceTopic() {
        return Topics.ROOM_EVENTS;
    }

    // Only the two events that onRoomEvent passes on get this far
    @Override
    public void handle(short shardId, String message) {
        if (RoomArchiveRequestedMessage.TYPE.equals(roomEventReader.readType(message))) {
            roomService.close(shardId, roomEventReader.readArchiveRequested(message));
        } else {
            roomService.putOnSale(shardId, roomEventReader.readRoomCreated(message));
        }
    }
}
