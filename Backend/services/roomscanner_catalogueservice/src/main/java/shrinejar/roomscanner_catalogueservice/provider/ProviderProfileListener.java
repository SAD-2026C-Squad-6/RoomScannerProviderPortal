package shrinejar.roomscanner_catalogueservice.provider;

import java.nio.charset.StandardCharsets;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.provider.dto.ProfileChangedMessage;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;
import shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives provider.profile-changed from the Account Service. A failure goes to the error handler in
 * KafkaListenerConfig: retried when it may pass, set aside on the dead-letter topic when it cannot.
 */
@Component
class ProviderProfileListener {

    static final String CORRELATION_HEADER = "correlationId";

    private final ProviderProfileApi providerProfileApi;
    private final JsonMapper jsonMapper;

    ProviderProfileListener(ProviderProfileApi providerProfileApi, JsonMapper jsonMapper) {
        this.providerProfileApi = providerProfileApi;
        this.jsonMapper = jsonMapper;
    }

    // idIsGroup: the id would become the consumer group, which kafka-setup does not allow
    @KafkaListener(id = "provider-profile", idIsGroup = false, topics = Topics.PROFILE_CHANGED)
    void onProfileChanged(ConsumerRecord<String, String> record) {
        // Account's correlationId when it sends one, otherwise the providerId, so the lines can still be followed
        try (Correlation.Scope scope = Correlation.open(correlationId(record))) {
            providerProfileApi.apply(parse(record.value()));
        }
    }

    private ProfileChangedMessage parse(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidMessageException("The message has no body");
        }
        try {
            return jsonMapper.readValue(value, ProfileChangedMessage.class);
        } catch (JacksonException ex) {
            throw new InvalidMessageException("The message is not a provider.profile-changed JSON object", ex);
        }
    }

    private static String correlationId(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader(CORRELATION_HEADER);
        return header == null ? record.key() : new String(header.value(), StandardCharsets.UTF_8);
    }
}
