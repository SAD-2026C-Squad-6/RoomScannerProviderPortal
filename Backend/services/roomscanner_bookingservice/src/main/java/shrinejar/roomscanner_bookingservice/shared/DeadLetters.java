package shrinejar.roomscanner_bookingservice.shared;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The dead-letter path (Research Board, Shared rules): a consumed message that keeps failing is moved to
 * {@value #TOPIC} with Spring's kafka_dlt-* headers (original topic, offset, error) and raises DLQ_MESSAGE, so it
 * no longer holds up the messages behind it. Once the cause is fixed, POST /internal/dead-letters/replay sends
 * every parked message back to its original topic.
 * shortcut: the replay endpoint has no sign-in; docker compose opens the service on this machine only (127.0.0.1).
 * Put it behind an admin sign-in before it is reachable from outside.
 */
@RestController
public class DeadLetters {

	public static final String TOPIC = "provider.booking.dead-letter";

	/** A parked message replay could not send: written by the Customer Portal, so only it can send it again. */
	record Skipped(String originalTopic, int partition, long offset, String key, String reason) {}

	record Replayed(int replayed, List<Skipped> skipped) {}

	private final KafkaTemplate<String, String> kafka;
	private final ConsumerFactory<String, String> consumers;
	private final AttentionLog attention;
	private final JsonMapper json;
	private final String group;

	DeadLetters(KafkaTemplate<String, String> kafka, ConsumerFactory<String, String> consumers, AttentionLog attention, JsonMapper json,
			@Value("${spring.kafka.consumer.group-id}") String group) {
		this.kafka = kafka;
		this.consumers = consumers;
		this.attention = attention;
		this.json = json;
		this.group = group;
	}

	/** Parks the message (any partition), then raises DLQ_MESSAGE. If parking fails, the message is retried, never lost. */
	public ConsumerRecordRecoverer recoverer() {
		var park = new DeadLetterPublishingRecoverer(kafka, (record, e) -> new TopicPartition(TOPIC, -1));
		return (record, e) -> {
			park.accept(record, e);
			attention.raise("DLQ_MESSAGE", details(record, e));
		};
	}

	Map<String, Object> details(ConsumerRecord<?, ?> record, Exception e) {
		var d = new LinkedHashMap<String, Object>();
		d.put("topic", record.topic());
		d.put("partition", record.partition());
		d.put("offset", record.offset());
		d.put("key", record.key());
		// The message's own ID when it has one (eventId, messageId, bookingId, roomId, providerId)
		try {
			JsonNode value = json.readTree(String.valueOf(record.value()));
			for (var id : List.of("eventId", "messageId", "bookingId", "roomId", "providerId")) {
				if (value.path(id).isString()) {
					d.put(id, value.path(id).asString());
					break;
				}
			}
		} catch (RuntimeException notJson) {
			// the error below says why
		}
		Throwable root = e;
		while (root.getCause() != null && root.getCause() != root) root = root.getCause();
		d.put("error", root.getClass().getSimpleName() + ": " + root.getMessage());
		d.put("deadLetterTopic", TOPIC);
		return d;
	}

	/**
	 * Sends every message parked since the last replay back to its original topic, in order, and remembers how far it
	 * got (its own consumer group). Only what was parked when the replay started: a message that fails again is parked
	 * again (and raises DLQ_MESSAGE again) for the next replay, so a replay always ends.
	 */
	@PostMapping("/internal/dead-letters/replay")
	synchronized Replayed replay() throws Exception {
		var props = new Properties();
		props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
		props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
		int replayed = 0;
		var skipped = new ArrayList<Skipped>();
		try (Consumer<String, String> consumer = consumers.createConsumer(group + ".dead-letter-replay", null, null, props)) {
			// Assigned, not subscribed: no group rebalance to wait for
			var partitions = consumer.partitionsFor(TOPIC).stream().map(p -> new TopicPartition(TOPIC, p.partition())).toList();
			consumer.assign(partitions);
			Map<TopicPartition, Long> end = consumer.endOffsets(partitions);
			while (partitions.stream().anyMatch(tp -> consumer.position(tp) < end.get(tp))) {
				var records = consumer.poll(Duration.ofSeconds(2));
				for (var r : records) {
					var tp = new TopicPartition(r.topic(), r.partition());
					if (r.offset() >= end.get(tp)) {
						consumer.seek(tp, end.get(tp)); // parked after this replay began: the next replay takes it
						continue;
					}
					String original = header(r, KafkaHeaders.DLT_ORIGINAL_TOPIC);
					if (original == null || !original.startsWith("provider.")) {
						skipped.add(new Skipped(original, r.partition(), r.offset(), r.key(),
								"Written by the Customer Portal: ask it to send the message again."));
						continue;
					}
					var out = new ProducerRecord<String, String>(original, r.key(), r.value());
					for (Header h : r.headers()) if (!h.key().startsWith("kafka_dlt-")) out.headers().add(h);
					kafka.send(out).get(10, TimeUnit.SECONDS);
					replayed++;
				}
				consumer.commitSync();
			}
		}
		return new Replayed(replayed, skipped);
	}

	private static String header(ConsumerRecord<?, ?> r, String name) {
		Header h = r.headers().lastHeader(name);
		return h == null ? null : new String(h.value(), StandardCharsets.UTF_8);
	}
}
