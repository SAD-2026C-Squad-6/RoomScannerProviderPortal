package shrinejar.roomscanner_bookingservice.partner;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * Answers one operation the Customer Portal asks for. A feature adds a bean of this type and the request reaches it.
 * Reading the message, finding the shard, repeating the reply of a repeated request and sending it are done here.
 */
public interface PartnerRequestHandler {

    /** The contract's operation name. Each one has exactly one handler. */
    String operation();

    /**
     * The provider the request is about, which decides the shard.
     *
     * @throws PartnerException when the data does not say it
     */
    UUID providerOf(JsonNode data);

    /**
     * Returns the reply's {@code data}. It runs in one transaction on the shard, together with saving the reply.
     *
     * @throws PartnerException to undo the work and answer with an error CP can act on; any other exception answers
     *     INTERNAL, and CP can ask again
     */
    Object handle(short shardId, PartnerRequest request);
}
