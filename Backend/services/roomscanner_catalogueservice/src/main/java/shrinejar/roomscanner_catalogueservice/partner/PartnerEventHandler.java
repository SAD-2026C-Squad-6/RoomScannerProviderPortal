package shrinejar.roomscanner_catalogueservice.partner;

import tools.jackson.databind.JsonNode;

/**
 * Takes one operation the Customer Portal sends without waiting for a reply, e.g. {@code event.favorited}. Nothing
 * goes out on the reply topic: a feature that has an answer publishes it itself, written with {@link PartnerReplyWriter}.
 */
public interface PartnerEventHandler {

    /** The contract's operation name. Each one has exactly one handler. */
    String operation();

    /**
     * Takes the message. The requests behind it wait, so only store it here and do slow work later. CP may send the
     * same message again, with the same messageId.
     *
     * <p>An exception hands the message in again; after a few tries it is set aside for a person.
     */
    void handle(PartnerRequest request);

    /**
     * Answers a message that breaks the rules of the envelope, so it never reached {@link #handle}.
     *
     * @param data what the message holds; missing or anything else when that is wrong too
     */
    void refuse(String correlationId, JsonNode data, PartnerError error);
}
