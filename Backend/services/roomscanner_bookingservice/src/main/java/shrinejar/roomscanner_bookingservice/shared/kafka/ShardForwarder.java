package shrinejar.roomscanner_bookingservice.shared.kafka;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.shared.event.Topics;

/**
 * Passes a received message on to its shard's own topic, unchanged and with the same key. Each of those topics has
 * its own consumer (ShardInbox), so while one shard is down the other shard's messages keep flowing, and the
 * messages of one room still arrive in order.
 */
@Component
public class ShardForwarder {

    /** Says which topic the message first came from. */
    static final String SOURCE_HEADER = "rs-source-topic";

    private static final int SEND_WAIT_SECONDS = 15;   // longer than Kafka's own 10 s limit, so a send has always ended

    private final KafkaTemplate<String, String> kafkaTemplate;

    ShardForwarder(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void forward(ConsumerRecord<String, String> record, short shardId) {
        String topic = shardId == 0 ? Topics.SHARD_0 : Topics.SHARD_1;
        ProducerRecord<String, String> forwarded = new ProducerRecord<>(topic, record.key(), record.value());
        forwarded.headers().add(SOURCE_HEADER, record.topic().getBytes(StandardCharsets.UTF_8));
        try {
            // Wait for Kafka to confirm, so the next message cannot overtake this one
            kafkaTemplate.send(forwarded).get(SEND_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();   // the service is stopping
            throw new IllegalStateException("Stopped while passing a message on to " + topic, ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("Could not pass a message on to " + topic, ex);
        }
    }
}
