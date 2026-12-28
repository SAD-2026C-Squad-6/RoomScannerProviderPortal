package shrinejar.roomscanner_catalogueservice.eventpicks;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.eventpicks.dto.EventNotification;
import shrinejar.roomscanner_catalogueservice.eventpicks.dto.EventPick;
import shrinejar.roomscanner_catalogueservice.eventpicks.dto.FavouritedEvent;
import shrinejar.roomscanner_catalogueservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_catalogueservice.partner.PartnerError;
import shrinejar.roomscanner_catalogueservice.partner.PartnerReplyWriter;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequest;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionLog;
import tools.jackson.databind.JsonNode;

/** Stores CP's messages before any other work (R9) and publishes every answer through the outbox (R11). */
@Service
class EventInboxService implements EventInboxApi {

    static final String ANSWER = "event.notification";

    private static final Logger log = LoggerFactory.getLogger(EventInboxService.class);

    private final EventInboxRepository eventInboxRepository;
    private final CityExternalApi cityExternalApi;
    private final OutboxExternalApi outboxExternalApi;
    private final PartnerReplyWriter partnerReplyWriter;
    private final AttentionLog attentionLog;
    private final String topic;
    private final int retries;
    private final Duration wait;
    private final Duration exhaustedWait;

    EventInboxService(
        EventInboxRepository eventInboxRepository,
        CityExternalApi cityExternalApi,
        OutboxExternalApi outboxExternalApi,
        PartnerReplyWriter partnerReplyWriter,
        AttentionLog attentionLog,
        @Value("${app.events.topic}") String topic,
        @Value("${app.events.retry-attempts}") int retries,
        @Value("${app.events.retry-after}") Duration wait,
        @Value("${app.events.exhausted-retry-after}") Duration exhaustedWait) {
        this.eventInboxRepository = eventInboxRepository;
        this.cityExternalApi = cityExternalApi;
        this.outboxExternalApi = outboxExternalApi;
        this.partnerReplyWriter = partnerReplyWriter;
        this.attentionLog = attentionLog;
        this.topic = topic;
        this.retries = retries;
        this.wait = wait;
        this.exhaustedWait = exhaustedWait;
    }

    @Override
    @Transactional
    public void receive(PartnerRequest request) {
        JsonNode data = request.data();
        if (eventInboxRepository.insert(request.messageId(), request.correlationId(), data)) {
            List<PartnerError.Detail> problems = problemsWith(data);
            if (!problems.isEmpty()) {
                String refusal = partnerReplyWriter.errorReply(request.correlationId(), ANSWER, invalid(problems));
                eventInboxRepository.close(request.messageId(), refusal);
                publish(request.correlationId(), data, refusal);
                log.info("Refused event message {}: {}", request.messageId(), problems);
            }
            return;
        }
        if (!eventInboxRepository.hasSameData(request.messageId(), data)) {
            log.warn("Event message {} came again with other data; the first one stays", request.messageId());
            refuse(request.correlationId(), data,
                invalid(List.of(new PartnerError.Detail("messageId", "Was already used for a message with other data"))));
            return;
        }
        eventInboxRepository.findAnswer(request.messageId()).ifPresentOrElse(answer -> {
            log.info("Event message {} came again, sending the same answer", request.messageId());
            publish(request.correlationId(), data, answer);
        }, () -> log.info("Event message {} came again while the first is being worked on", request.messageId()));
    }

    @Override
    @Transactional
    public void refuse(String correlationId, JsonNode data, PartnerError error) {
        publish(correlationId, data, partnerReplyWriter.errorReply(correlationId, ANSWER, error));
    }

    @Override
    @Transactional
    public Optional<FavouritedEvent> claimDue() {
        return eventInboxRepository.claimDue(retries, wait, exhaustedWait);
    }

    @Override
    @Transactional
    public void answer(FavouritedEvent event, List<EventPick> picks) {
        String searchPath = "/search?cityId=" + URLEncoder.encode(event.cityId(), StandardCharsets.UTF_8);
        String answer = partnerReplyWriter.reply(event.correlationId(), ANSWER,
            new EventNotification(event.eventId(), event.cityId(), event.data().get("event"), picks, searchPath));
        if (eventInboxRepository.close(event.messageId(), answer)) {
            publish(event.correlationId(), event.data(), answer);
            log.info("Answered event {} in {} with {} providers", event.eventId(), event.cityId(), picks.size());
        }
    }

    @Override
    @Transactional
    public void attemptFailed(FavouritedEvent event) {
        log.warn("No answer yet for event {} (attempt {}), it stays stored and is tried again", event.eventId(), event.attempts());
        if (eventInboxRepository.markExhausted(event.messageId(), retries)) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("eventId", event.eventId());
            details.put("cityId", event.cityId());
            details.put("messageId", event.messageId());
            details.put("receivedAt", event.receivedAt());
            details.put("retries", retries);
            attentionLog.raise(AttentionCode.EVENT_RETRY_EXHAUSTED, details);
        }
    }

    // Keyed by event, so everything about one event stays in order
    private void publish(String correlationId, JsonNode data, String message) {
        JsonNode eventId = data.path("eventId");
        outboxExternalApi.recordMessage(topic, isText(eventId) ? eventId.stringValue() : correlationId, message);
    }

    private List<PartnerError.Detail> problemsWith(JsonNode data) {
        List<PartnerError.Detail> problems = new ArrayList<>();
        if (!isText(data.path("eventId"))) {
            problems.add(new PartnerError.Detail("eventId", "Is required"));
        }
        if (!isText(data.path("cityId"))) {
            problems.add(new PartnerError.Detail("cityId", "Is required"));
        } else if (cityExternalApi.findCity(data.get("cityId").stringValue()).isEmpty()) {
            problems.add(new PartnerError.Detail("cityId", "Is not in the city list"));
        }
        if (!data.path("event").isObject()) {
            problems.add(new PartnerError.Detail("event", "Is required"));
        }
        return problems;
    }

    private static boolean isText(JsonNode value) {
        return value.isString() && !value.stringValue().isBlank();
    }

    private static PartnerError invalid(List<PartnerError.Detail> problems) {
        return new PartnerError(PartnerError.INVALID_REQUEST, "The event is not valid", problems);
    }
}
