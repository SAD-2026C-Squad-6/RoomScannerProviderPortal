package shrinejar.roomscanner_bookingservice.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.kafka.support.SendResult;

import tools.jackson.databind.json.JsonMapper;

class DeadLettersTest {

	@SuppressWarnings("unchecked")
	KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
	AttentionLog attention = mock(AttentionLog.class);
	@SuppressWarnings("unchecked")
	DeadLetters deadLetters = new DeadLetters(kafka, mock(ConsumerFactory.class), attention, JsonMapper.builder().build(), "ppuser.test");

	@Test
	@SuppressWarnings({ "unchecked", "rawtypes" })
	void aMessageThatKeepsFailingIsParkedWithItsOriginAndRaisesDlqMessage() {
		when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
		var record = new ConsumerRecord<>("provider.room.sellable", 2, 41L, "r1", "{\"roomId\":\"r1\",\"asOf\":\"not a time\"}");

		deadLetters.recoverer().accept(record, new IllegalStateException("handler failed", new IllegalArgumentException("bad asOf")));

		ArgumentCaptor<ProducerRecord> parked = ArgumentCaptor.forClass(ProducerRecord.class);
		verify(kafka).send(parked.capture());
		assertThat(parked.getValue().topic()).isEqualTo(DeadLetters.TOPIC);
		assertThat(parked.getValue().partition()).isNull(); // any partition: the dead-letter topic need not match the source's
		assertThat(new String(parked.getValue().headers().lastHeader(KafkaHeaders.DLT_ORIGINAL_TOPIC).value(), StandardCharsets.UTF_8))
				.isEqualTo("provider.room.sellable");
		ArgumentCaptor<Map> details = ArgumentCaptor.forClass(Map.class);
		verify(attention).raise(eq("DLQ_MESSAGE"), details.capture());
		assertThat(details.getValue()).containsEntry("topic", "provider.room.sellable").containsEntry("offset", 41L)
				.containsEntry("roomId", "r1").containsEntry("error", "IllegalArgumentException: bad asOf");
	}
}
