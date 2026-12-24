package shrinejar.roomscanner_catalogueservice.partner;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;
import tools.jackson.databind.JsonNode;

/** Receives CP's requests, passes each to the handler of its operation and sends back what the handler returns. */
@Component
class PartnerRequestListener {

    private static final Logger log = LoggerFactory.getLogger(PartnerRequestListener.class);

    private static final int SEND_WAIT_SECONDS = 15;   // longer than Kafka's own delivery timeout, so a send has always ended

    private final Map<String, PartnerRequestHandler> handlers;
    private final Map<String, PartnerEventHandler> eventHandlers;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final PartnerMessages messages;
    private final PartnerProperties properties;

    PartnerRequestListener(
        List<PartnerRequestHandler> handlers,
        List<PartnerEventHandler> eventHandlers,
        KafkaTemplate<String, String> kafkaTemplate,
        PartnerMessages messages,
        PartnerProperties properties) {
        // Two handlers for one operation stop the service from starting
        this.handlers = handlers.stream().collect(Collectors.toUnmodifiableMap(PartnerRequestHandler::operation, Function.identity()));
        this.eventHandlers = eventHandlers.stream().collect(Collectors.toUnmodifiableMap(PartnerEventHandler::operation, Function.identity()));
        this.kafkaTemplate = kafkaTemplate;
        this.messages = messages;
        this.properties = properties;
    }

    // idIsGroup: the id would become the consumer group, which kafka-setup does not allow
    @KafkaListener(id = "partner-requests", idIsGroup = false, topics = "${app.partner.requests-in}")
    void onRequest(ConsumerRecord<String, String> record) {
        JsonNode message = messages.parse(record.value());
        if (message == null) {
            throw new InvalidMessageException("The message is not a JSON object");
        }
        String operation = PartnerMessages.text(message, "operation");
        if (operation == null) {
            throw new InvalidMessageException("operation is required");
        }
        PartnerRequestHandler handler = handlers.get(operation);
        PartnerEventHandler eventHandler = eventHandlers.get(operation);
        if (handler == null && eventHandler == null) {
            // CP sends every request to one topic, so Booking and payment's are here too, and that service answers them
            log.debug("Left {} for another service", operation);
            return;
        }
        String correlationId = PartnerMessages.text(message, "correlationId");
        if (correlationId == null) {
            throw new InvalidMessageException("correlationId is required: without it CP cannot match a reply");
        }
        try (Correlation.Scope scope = Correlation.open(correlationId)) {
            if (eventHandler != null) {
                take(eventHandler, correlationId, message);
            } else {
                reply(correlationId, answer(handler, operation, correlationId, message));
            }
        }
    }

    private static void take(PartnerEventHandler handler, String correlationId, JsonNode message) {
        PartnerRequest request;
        try {
            request = request(correlationId, message);
        } catch (PartnerException ex) {
            log.info("Refused {}: {}", handler.operation(), ex.getMessage());
            handler.refuse(correlationId, message.path("data"), ex.error());
            return;
        }
        handler.handle(request);
        log.info("Took {}", handler.operation());
    }

    private String answer(PartnerRequestHandler handler, String operation, String correlationId, JsonNode message) {
        try {
            Object data = handler.handle(request(correlationId, message));
            String reply = messages.reply(correlationId, operation, data);
            log.info("Answered {}", operation);
            return reply;
        } catch (PartnerException ex) {
            log.info("Refused {}: {}", operation, ex.getMessage());
            return messages.errorReply(correlationId, operation, ex.error());
        } catch (RuntimeException ex) {
            // Answered rather than retried here: a retry would hold up every request behind it, and CP asks again itself
            log.error("Could not answer {}", operation, ex);
            return messages.errorReply(correlationId, operation, new PartnerError(PartnerError.INTERNAL,
                "The Provider Portal could not answer. Try again later.", List.of()));
        }
    }

    private static PartnerRequest request(String correlationId, JsonNode message) {
        String messageId = PartnerMessages.text(message, "messageId");
        if (messageId == null) {
            throw invalid("messageId", "Is required");
        }
        if (!PartnerMessages.SCHEMA_VERSION.equals(PartnerMessages.text(message, "schemaVersion"))) {
            throw invalid("schemaVersion", "Must be " + PartnerMessages.SCHEMA_VERSION);
        }
        return new PartnerRequest(messageId, correlationId, message.path("data"));
    }

    private static PartnerException invalid(String field, String issue) {
        return new PartnerException(new PartnerError(PartnerError.INVALID_REQUEST, "The request is not valid",
            List.of(new PartnerError.Detail(field, issue))));
    }

    // Waits for the send. A failure goes to the error handler, which hands the request in again
    private void reply(String correlationId, String message) {
        ProducerRecord<String, String> record = new ProducerRecord<>(properties.repliesOut(), correlationId, message);
        record.headers().add(PartnerHeaders.CORRELATION_ID, correlationId.getBytes(StandardCharsets.UTF_8));
        try {
            kafkaTemplate.send(record).get(SEND_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();   // the service is stopping; the request is read again after the start
            throw new IllegalStateException("Stopped while replying to CP", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("Could not send the reply to CP", ex);
        }
    }
}
