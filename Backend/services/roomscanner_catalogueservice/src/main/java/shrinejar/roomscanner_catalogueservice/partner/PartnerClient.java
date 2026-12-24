package shrinejar.roomscanner_catalogueservice.partner;

import tools.jackson.databind.JsonNode;

/**
 * Asks the Customer Portal something over Kafka and waits for the answer (INT-U01 to U03). This and
 * {@link PartnerRequestHandler} are the only two types a feature needs from this package.
 */
public interface PartnerClient {

    /**
     * Sends the request and waits for its reply, sending it again on the agreed schedule while CP is silent.
     * Blocks for up to 18 seconds, so never call it inside a database transaction.
     *
     * @param operation the contract's name, e.g. {@code rating.stats.get}
     * @param key the message key agreed for that operation, e.g. the providerId for ratings
     * @param data the request body; written as JSON
     * @return the reply's {@code data}
     * @throws PartnerException when CP answered with an error
     * @throws PartnerUnavailableException when CP did not answer after the last resend
     */
    JsonNode ask(String operation, String key, Object data);
}
