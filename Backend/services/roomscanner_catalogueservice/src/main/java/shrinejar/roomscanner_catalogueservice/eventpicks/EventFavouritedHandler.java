package shrinejar.roomscanner_catalogueservice.eventpicks;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.partner.PartnerError;
import shrinejar.roomscanner_catalogueservice.partner.PartnerEventHandler;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequest;
import tools.jackson.databind.JsonNode;

/**
 * E1: a customer favourited an event (PP-EVENT-S01, S02, U01). The only answer is {@code event.notification} on CP's
 * event topic, for success and failure.
 */
@Component
class EventFavouritedHandler implements PartnerEventHandler {

    private final EventInboxApi eventInboxApi;

    EventFavouritedHandler(EventInboxApi eventInboxApi) {
        this.eventInboxApi = eventInboxApi;
    }

    @Override
    public String operation() {
        return "event.favorited";
    }

    @Override
    public void handle(PartnerRequest request) {
        eventInboxApi.receive(request);
    }

    @Override
    public void refuse(String correlationId, JsonNode data, PartnerError error) {
        eventInboxApi.refuse(correlationId, data, error);
    }
}
