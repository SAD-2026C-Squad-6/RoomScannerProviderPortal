package shrinejar.roomscanner_bookingservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class KafkaTraceTest {

	@Test
	void logsTopicKeyAndSourceButNeverThePayload(CapturedOutput output) {
		var record = new ConsumerRecord<Object, Object>("provider.booking.shard-1", 2, 5L, "bk-1", "{\"guestName\":\"Linh\"}");
		record.headers().add("rs-source-topic", "customer.booking.requested".getBytes(StandardCharsets.UTF_8));

		var passed = new KafkaTrace().kafkaRecordInterceptor().intercept(record, null);

		assertThat(passed).isSameAs(record);
		assertThat(output).contains("Kafka in  provider.booking.shard-1 key=bk-1 partition=2 (from customer.booking.requested)")
				.doesNotContain("Linh");
	}
}
