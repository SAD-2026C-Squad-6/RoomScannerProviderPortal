package shrinejar.roomscanner_catalogueservice.partner;

import tools.jackson.databind.JsonNode;

/** A request from the Customer Portal. The messageId stays the same when CP sends it again. */
public record PartnerRequest(String messageId, String correlationId, JsonNode data) {}
