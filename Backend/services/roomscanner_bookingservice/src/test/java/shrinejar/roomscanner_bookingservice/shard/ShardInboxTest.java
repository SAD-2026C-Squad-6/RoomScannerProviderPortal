package shrinejar.roomscanner_bookingservice.shard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;

class ShardInboxTest {

	@SuppressWarnings("unchecked")
	KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
	ShardInbox inbox = new ShardInbox(kafka);

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private ArgumentCaptor<ProducerRecord<String, String>> sent() {
		ArgumentCaptor<ProducerRecord<String, String>> captor = (ArgumentCaptor) ArgumentCaptor.forClass(ProducerRecord.class);
		verify(kafka, org.mockito.Mockito.atLeastOnce()).send(captor.capture());
		return captor;
	}

	@Test
	void aMessageGoesUnchangedToItsProvidersShardWithTheSameKey() {
		when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));

		inbox.forward(new ConsumerRecord<>("customer.booking.requested", 2, 7L, "bk-1", "{\"a\":1}"), "provider-b");

		var out = sent().getValue();
		assertThat(out.topic()).isEqualTo(ShardInbox.SHARD_1); // provider-b is in bucket 48
		assertThat(out.key()).isEqualTo("bk-1");
		assertThat(out.value()).isEqualTo("{\"a\":1}");
		assertThat(new String(out.headers().lastHeader(ShardInbox.SOURCE).value(), StandardCharsets.UTF_8)).isEqualTo("customer.booking.requested");
	}

	@Test
	void aMessageWithoutProviderGoesToEveryShard() {
		when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));

		inbox.forwardToAll(new ConsumerRecord<>("customer.booking.cancelled", 0, 1L, "bk-1", "{}"));

		verify(kafka, times(2)).send(any(ProducerRecord.class));
		assertThat(sent().getAllValues()).extracting(ProducerRecord::topic).containsExactly(ShardInbox.SHARD_0, ShardInbox.SHARD_1);
	}

	@Test
	void eachShardsConsumerRunsTheHandlerOnThatShard() {
		var ranOn = new ArrayList<Integer>();
		inbox.handle("customer.booking.requested", payload -> ranOn.add(Shards.current()));
		var record = new ConsumerRecord<String, String>(ShardInbox.SHARD_1, 0, 0L, "bk-1", "{}");
		record.headers().add(ShardInbox.SOURCE, "customer.booking.requested".getBytes(StandardCharsets.UTF_8));

		inbox.receive(1, record);

		assertThat(ranOn).containsExactly(1);
		assertThat(Shards.current()).isNull();
	}
}
