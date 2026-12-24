package shrinejar.roomscanner_catalogueservice.partner;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/** Sends our requests to CP and hands each reply to the caller that is waiting for it. */
@Component
class KafkaPartnerClient implements PartnerClient {

    private static final Logger log = LoggerFactory.getLogger(KafkaPartnerClient.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final PartnerMessages messages;
    private final PartnerProperties properties;

    // correlationId -> the caller waiting for that reply
    private final Map<String, CompletableFuture<JsonNode>> waiting = new ConcurrentHashMap<>();

    KafkaPartnerClient(KafkaTemplate<String, String> kafkaTemplate, PartnerMessages messages, PartnerProperties properties) {
        this.kafkaTemplate = kafkaTemplate;
        this.messages = messages;
        this.properties = properties;
    }

    @Override
    public JsonNode ask(String operation, String key, Object data) {
        String correlationId = UUID.randomUUID().toString();
        // Written once: a resend must be the same message to the letter, as CP keeps a hash of it and takes the same
        // messageId with another body for a conflict
        String message = messages.request(UUID.randomUUID().toString(), correlationId, operation, data);
        CompletableFuture<JsonNode> reply = new CompletableFuture<>();
        waiting.put(correlationId, reply);
        try {
            return result(sendUntilAnswered(operation, key, correlationId, message, reply));
        } finally {
            waiting.remove(correlationId);
        }
    }

    private JsonNode sendUntilAnswered(
        String operation, String key, String correlationId, String message, CompletableFuture<JsonNode> reply) {
        List<Duration> waits = properties.replyWaits();
        for (int sent = 0; sent < waits.size(); sent++) {
            if (sent > 0) {
                log.info("No reply from CP to {} {} yet, resend {} of {}", operation, correlationId, sent, waits.size() - 1);
            }
            // The wait includes the send, which blocks for some seconds when Kafka is down
            long deadline = System.nanoTime() + waits.get(sent).toNanos();
            send(operation, key, correlationId, message);
            try {
                return reply.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            } catch (TimeoutException ex) {
                // silent so far: send it again, or give up below
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();   // the service is stopping
                throw new PartnerUnavailableException("Stopped waiting for CP's reply to " + operation);
            } catch (ExecutionException ex) {
                throw new IllegalStateException(ex);  // replies are only ever completed with a value
            }
        }
        log.warn("CP did not answer {} {} after {} resends", operation, correlationId, waits.size() - 1);
        throw new PartnerUnavailableException("CP did not answer " + operation);
    }

    // A failed send is treated like a missing reply: the next resend tries again
    private void send(String operation, String key, String correlationId, String message) {
        ProducerRecord<String, String> record = new ProducerRecord<>(properties.requestsOut(), key, message);
        record.headers().add(PartnerHeaders.CORRELATION_ID, correlationId.getBytes(StandardCharsets.UTF_8));
        record.headers().add(PartnerHeaders.REPLY_TOPIC, properties.repliesIn().getBytes(StandardCharsets.UTF_8));
        try {
            kafkaTemplate.send(record).whenComplete((sent, ex) -> {
                if (ex != null) {
                    log.warn("Could not send {} {} to CP: {}", operation, correlationId, ex.toString());
                }
            });
        } catch (RuntimeException ex) {
            log.warn("Could not send {} {} to CP: {}", operation, correlationId, ex.toString());
        }
    }

    private static JsonNode result(JsonNode reply) {
        if (reply.get("ok").booleanValue()) {
            return reply.path("data");
        }
        throw new PartnerException(PartnerMessages.error(reply));
    }

    /** Hands over a reply. False when nobody waits for it: it came too late, or another service asked. */
    boolean accept(String correlationId, JsonNode reply) {
        CompletableFuture<JsonNode> caller = waiting.get(correlationId);
        return caller != null && caller.complete(reply);
    }
}
