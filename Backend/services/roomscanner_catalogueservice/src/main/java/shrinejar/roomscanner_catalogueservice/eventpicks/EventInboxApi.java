package shrinejar.roomscanner_catalogueservice.eventpicks;

import java.util.List;
import java.util.Optional;

import shrinejar.roomscanner_catalogueservice.eventpicks.dto.EventPick;
import shrinejar.roomscanner_catalogueservice.eventpicks.dto.FavouritedEvent;
import shrinejar.roomscanner_catalogueservice.partner.PartnerError;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequest;
import tools.jackson.databind.JsonNode;

/** CP's favourited events and our one answer to each. Every method is one short transaction. */
interface EventInboxApi {

    /**
     * Stores the message to be answered soon, or answers at once: with an error when it cannot be used, and with the
     * same answer as before when CP sends it again. A copy of one still being worked on is ignored.
     */
    void receive(PartnerRequest request);

    /** Publishes an error for a message that is not worth storing. */
    void refuse(String correlationId, JsonNode data, PartnerError error);

    /** The next event to work on, if any. It comes up again later unless it is answered before that. */
    Optional<FavouritedEvent> claimDue();

    /** Publishes the answer and closes the event, both or neither. Does nothing when it has been answered already. */
    void answer(FavouritedEvent event, List<EventPick> picks);

    /** An attempt without ratings: raises EVENT_RETRY_EXHAUSTED once when it was the last of the quick ones. */
    void attemptFailed(FavouritedEvent event);
}
