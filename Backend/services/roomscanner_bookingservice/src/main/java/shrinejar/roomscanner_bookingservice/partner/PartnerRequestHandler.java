package shrinejar.roomscanner_bookingservice.partner;

import tools.jackson.databind.JsonNode;

/**
 * Answers one operation the Customer Portal asks for. A feature adds a bean of this type and the request reaches it.
 * Reading the message, finding the shard, repeating the reply of a repeated change and sending it are done here.
 */
public interface PartnerRequestHandler {

    /** The contract's operation name. Each one has exactly one handler. */
    String operation();

    /**
     * The shard the request belongs to. Ask ShardRouter when the data names the provider, and ShardedId when it only has
     * a bookingRef.
     *
     * @throws PartnerException when the data does not say it
     */
    short shardOf(JsonNode data);

    /**
     * Whether it only reads. The same read again runs again and shows how things are now, and nothing is saved. The same
     * change again gets its first reply.
     */
    default boolean isRead() {
        return false;
    }

    /**
     * Returns the reply's {@code data}, or a {@link PartnerError} to answer with that error and still keep the work. It
     * runs in one transaction on the shard, together with saving the reply.
     *
     * @throws PartnerException to undo the work and answer with an error CP can act on; any other exception answers
     *     INTERNAL, and CP can ask again
     */
    Object handle(short shardId, PartnerRequest request);
}
