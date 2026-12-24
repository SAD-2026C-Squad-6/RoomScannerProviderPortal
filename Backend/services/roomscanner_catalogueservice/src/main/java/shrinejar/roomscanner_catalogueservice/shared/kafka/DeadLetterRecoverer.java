package shrinejar.roomscanner_catalogueservice.shared.kafka;

import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;

import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionLog;

/**
 * What happens to a message that failed for good: it is set aside on the dead-letter topic, so the messages behind
 * it keep flowing, and a person is told with DLQ_MESSAGE (guide, S6). If setting it aside fails, the error goes
 * back to the error handler and the message is tried again later rather than lost.
 */
class DeadLetterRecoverer implements ConsumerRecordRecoverer {

    private final ConsumerRecordRecoverer publisher;
    private final AttentionLog attentionLog;

    DeadLetterRecoverer(ConsumerRecordRecoverer publisher, AttentionLog attentionLog) {
        this.publisher = publisher;
        this.attentionLog = attentionLog;
    }

    @Override
    public void accept(ConsumerRecord<?, ?> record, Exception ex) {
        publisher.accept(record, ex);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("topic", record.topic());
        details.put("partition", record.partition());
        details.put("offset", record.offset());
        details.put("key", record.key());
        details.put("error", rootMessage(ex));
        attentionLog.raise(AttentionCode.DLQ_MESSAGE, details);
    }

    // The listener's own exception, not Spring's wrapper around it
    private static String rootMessage(Throwable ex) {
        Throwable cause = ex;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getClass().getSimpleName() + ": " + cause.getMessage();
    }
}
