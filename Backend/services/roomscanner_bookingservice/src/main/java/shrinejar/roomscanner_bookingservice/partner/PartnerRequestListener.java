package shrinejar.roomscanner_bookingservice.partner;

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

import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.kafka.InvalidMessageException;
import shrinejar.roomscanner_bookingservice.shared.kafka.ShardForwarder;
import shrinejar.roomscanner_bookingservice.shared.kafka.ShardMessageHandler;
import tools.jackson.databind.JsonNode;

/** Receives CP's requests, passes each on to its provider's shard, and there answers it and sends the reply. */
@Component
class PartnerRequestListener implements ShardMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(PartnerRequestListener.class);

    private static final int SEND_WAIT_SECONDS = 15;   // longer than Kafka's own 10 s limit, so a send has always ended

    private final Map<String, PartnerRequestHandler> handlers;
    private final PartnerRequestService partnerRequestService;
    private final ShardForwarder shardForwarder;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final PartnerMessages messages;

    PartnerRequestListener(
        List<PartnerRequestHandler> handlers,
        PartnerRequestService partnerRequestService,
        ShardForwarder shardForwarder,
        KafkaTemplate<String, String> kafkaTemplate,
        PartnerMessages messages
    ) {
        // Two handlers for one operation stop the service from starting
        this.handlers = handlers.stream().collect(Collectors.toUnmodifiableMap(PartnerRequestHandler::operation, Function.identity()));
        this.partnerRequestService = partnerRequestService;
        this.shardForwarder = shardForwarder;
        this.kafkaTemplate = kafkaTemplate;
        this.messages = messages;
    }

    // idIsGroup: the id would become the consumer group, which kafka-setup does not allow
    @KafkaListener(id = "partner-requests", idIsGroup = false, topics = Topics.PARTNER_REQUESTS)
    void onRequest(ConsumerRecord<String, String> record) {
        JsonNode message = messages.parse(record.value());
        if (message == null) {
            throw new InvalidMessageException("The message is not a JSON object");
        }
        String operation = PartnerMessages.text(message, "operation");
        if (operation == null) {
            throw new InvalidMessageException("operation is missing");
        }
        PartnerRequestHandler handler = handlers.get(operation);
        if (handler == null) {
            // CP sends every request to one topic, so the Catalogue's are here too, and that service answers them
            log.debug("Left {} for another service", operation);
            return;
        }
        if (PartnerMessages.text(message, "correlationId") == null) {
            throw new InvalidMessageException("correlationId is missing: without it CP cannot match a reply");
        }
        shardForwarder.forward(record, findShard(handler, message));
    }

    private static short findShard(PartnerRequestHandler handler, JsonNode message) {
        try {
            return ShardRouter.getDestinationShard(handler.providerOf(message.path("data")));
        } catch (PartnerException ex) {
            return 0;   // no provider to go by: any shard can answer that the request is wrong
        }
    }

    @Override
    public String sourceTopic() {
        return Topics.PARTNER_REQUESTS;
    }

    // Only a request that onRequest passed on gets this far
    @Override
    public void handle(short shardId, String value) {
        JsonNode message = messages.parse(value);
        PartnerRequestHandler handler = handlers.get(PartnerMessages.text(message, "operation"));
        send(PartnerMessages.text(message, "correlationId"), partnerRequestService.answer(shardId, handler, value));
    }

    // Waits for the send. After a failure the request is handled again, which finds the saved reply and sends that
    private void send(String correlationId, String reply) {
        ProducerRecord<String, String> record = new ProducerRecord<>(Topics.PARTNER_REPLIES, correlationId, reply);
        record.headers().add("correlationId", correlationId.getBytes(StandardCharsets.UTF_8));
        try {
            kafkaTemplate.send(record).get(SEND_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();   // the service is stopping
            throw new IllegalStateException("Stopped while replying to CP", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("Could not send the reply to CP", ex);
        }
    }
}
