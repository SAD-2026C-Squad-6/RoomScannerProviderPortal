package shrinejar.roomscanner_bookingservice.partner;

import tools.jackson.databind.JsonNode;

/** A request from the Customer Portal. sentAt is as CP wrote it, null when it is missing. */
public record PartnerRequest(String messageId, String correlationId, String sentAt, JsonNode data) {}
