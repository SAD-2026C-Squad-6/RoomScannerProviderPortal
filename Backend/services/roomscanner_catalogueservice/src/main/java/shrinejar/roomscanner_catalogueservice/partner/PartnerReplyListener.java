package shrinejar.roomscanner_catalogueservice.partner;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/**
 * Receives CP's replies. Every running copy of this service reads all of them, in a consumer group of its own, because
 * only the copy that asked has the caller waiting. It starts at the newest message: a reply from before the start has
 * nobody waiting for it.
 */
@Component
class PartnerReplyListener {

    private static final Logger log = LoggerFactory.getLogger(PartnerReplyListener.class);

    private final KafkaPartnerClient partnerClient;
    private final PartnerMessages messages;

    PartnerReplyListener(KafkaPartnerClient partnerClient, PartnerMessages messages) {
        this.partnerClient = partnerClient;
        this.messages = messages;
    }

    @KafkaListener(id = "partner-replies", topics = "${app.partner.replies-in}",
        groupId = "${spring.kafka.consumer.group-id}.replies.${random.uuid}", properties = "auto.offset.reset=latest")
    void onReply(ConsumerRecord<String, String> record) {
        JsonNode reply = messages.parse(record.value());
        String correlationId = reply == null ? null : PartnerMessages.text(reply, "correlationId");
        if (correlationId == null || !reply.path("ok").isBoolean()) {
            // Not set aside for a person: we ask again, and if CP keeps answering like this it counts as silent
            log.warn("Ignored a reply from CP that has no correlationId or no ok: {} offset {}", record.topic(), record.offset());
            return;
        }
        if (!partnerClient.accept(correlationId, reply)) {
            // Usual on this shared topic: Booking and payment's replies come here too, and so do repeats
            log.debug("Dropped reply {}: nobody here is waiting for it", correlationId);
        }
    }
}
