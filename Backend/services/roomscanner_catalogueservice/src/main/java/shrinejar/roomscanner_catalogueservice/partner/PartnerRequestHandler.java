package shrinejar.roomscanner_catalogueservice.partner;

/**
 * Answers one operation the Customer Portal asks for. A feature adds a bean of this type and the request reaches it;
 * reading the message, matching the reply to it and sending the reply are done here in this package.
 */
public interface PartnerRequestHandler {

    /** The contract's operation name, e.g. {@code catalogue.cities.list}. Each one has exactly one handler. */
    String operation();

    /**
     * Returns the reply's {@code data}. CP sends the same request again when a reply is late, so handling it twice
     * must be harmless: a read simply runs again, anything that changes data remembers the messageId.
     *
     * @throws PartnerException to answer with an error CP can act on; any other exception answers INTERNAL
     */
    Object handle(PartnerRequest request);
}
