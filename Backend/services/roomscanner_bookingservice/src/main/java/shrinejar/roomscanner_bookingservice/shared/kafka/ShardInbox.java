package shrinejar.roomscanner_bookingservice.shared.kafka;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.shared.event.Topics;

/**
 * Receives the messages ShardForwarder passed on and gives each to the handler of the topic it first came from.
 * One listener with its own consumer group per shard, so a shard that is down holds up only its own messages.
 */
@Component
class ShardInbox {

    private final Map<String, ShardMessageHandler> handlers;

    ShardInbox(List<ShardMessageHandler> handlers) {
        this.handlers = handlers.stream().collect(Collectors.toMap(ShardMessageHandler::sourceTopic, Function.identity()));
    }

    @KafkaListener(id = "booking-shard-0", groupId = "${spring.kafka.consumer.group-id}.shard-0", topics = Topics.SHARD_0)
    void onShard0(ConsumerRecord<String, String> record) {
        receive((short) 0, record);
    }

    @KafkaListener(id = "booking-shard-1", groupId = "${spring.kafka.consumer.group-id}.shard-1", topics = Topics.SHARD_1)
    void onShard1(ConsumerRecord<String, String> record) {
        receive((short) 1, record);
    }

    private void receive(short shardId, ConsumerRecord<String, String> record) {
        Header source = record.headers().lastHeader(ShardForwarder.SOURCE_HEADER);
        String sourceTopic = source == null ? null : new String(source.value(), StandardCharsets.UTF_8);
        ShardMessageHandler handler = sourceTopic == null ? null : handlers.get(sourceTopic);
        if (handler == null) {
            throw new InvalidMessageException("No handler for messages from topic " + sourceTopic);
        }
        handler.handle(shardId, record.value());
    }
}
