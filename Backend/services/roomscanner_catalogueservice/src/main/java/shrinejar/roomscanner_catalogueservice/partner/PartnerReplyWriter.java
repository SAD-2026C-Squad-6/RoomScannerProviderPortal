package shrinejar.roomscanner_catalogueservice.partner;

/** Writes complete messages for CP, for a feature that does not answer on the reply topic. */
public interface PartnerReplyWriter {

    String reply(String correlationId, String operation, Object data);

    String errorReply(String correlationId, String operation, PartnerError error);
}
