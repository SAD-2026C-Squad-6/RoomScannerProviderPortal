package shrinejar.roomscanner_bookingservice.shard;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * One Kafka topic per Booking shard. Listeners on the incoming topics only read the providerId and pass the message
 * here, unchanged and with the same key, to its shard's topic; each shard's topic has its own consumer, which runs
 * the handler on that shard. So while a shard is down (its messages are retried until it is back), the other
 * shard's messages keep flowing, and one booking's or room's messages still arrive in order.
 */
@Component
public class ShardInbox {

	public static final String SHARD_0 = "provider.booking.shard-0";
	public static final String SHARD_1 = "provider.booking.shard-1";
	static final String SOURCE = "rs-source-topic";

	private static final Logger log = LoggerFactory.getLogger(ShardInbox.class);

	private final KafkaTemplate<String, String> kafka;
	private final Map<String, Consumer<String>> handlers = new ConcurrentHashMap<>();

	ShardInbox(KafkaTemplate<String, String> kafka) {
		this.kafka = kafka;
	}

	static String topic(int shard) {
		return shard == 0 ? SHARD_0 : SHARD_1;
	}

	/** Who handles messages that came from this topic, once they reach their shard. */
	public void handle(String sourceTopic, Consumer<String> handler) {
		handlers.put(sourceTopic, handler);
	}

	/** Passes the message to the provider's shard. */
	public void forward(ConsumerRecord<String, String> record, String providerId) {
		send(Shards.shardOf(providerId), record);
	}

	/** For a message that does not say its provider: every shard gets it, and the one that has the row acts on it. */
	public void forwardToAll(ConsumerRecord<String, String> record) {
		for (int shard = 0; shard < Shards.COUNT; shard++) send(shard, record);
	}

	private void send(int shard, ConsumerRecord<String, String> record) {
		var out = new ProducerRecord<>(topic(shard), record.key(), record.value());
		out.headers().add(SOURCE, record.topic().getBytes(StandardCharsets.UTF_8));
		try {
			kafka.send(out).get(10, TimeUnit.SECONDS); // in order: the next message waits for this one
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		} catch (Exception e) {
			throw new IllegalStateException("Could not pass " + record.topic() + " to booking shard " + shard, e);
		}
	}

	// One listener (and consumer) per shard, so a shard that is down holds up only its own topic.
	@KafkaListener(topics = SHARD_0)
	void shard0(ConsumerRecord<String, String> record) {
		receive(0, record);
	}

	@KafkaListener(topics = SHARD_1)
	void shard1(ConsumerRecord<String, String> record) {
		receive(1, record);
	}

	void receive(int shard, ConsumerRecord<String, String> record) {
		var header = record.headers().lastHeader(SOURCE);
		var source = header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
		var handler = source == null ? null : handlers.get(source);
		if (handler == null) {
			log.warn("Dropped a message on {} from unknown topic {}", record.topic(), source);
			return;
		}
		Shards.on(shard, () -> handler.accept(record.value()));
	}
}
