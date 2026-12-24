package shrinejar.roomscanner_catalogueservice.partner;

/** Kafka headers that repeat what a reader may want without opening the message. The envelope is what counts. */
final class PartnerHeaders {

    static final String CORRELATION_ID = "correlationId";
    static final String REPLY_TOPIC = "replyTopic";

    private PartnerHeaders() {}
}
