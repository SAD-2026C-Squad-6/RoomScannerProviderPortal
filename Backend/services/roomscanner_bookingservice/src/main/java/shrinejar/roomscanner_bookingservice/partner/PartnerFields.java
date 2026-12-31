package shrinejar.roomscanner_bookingservice.partner;

import java.util.List;
import java.util.stream.Stream;

import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.JsonNode;

/** Reads the fields of a request's data, for the handlers. */
public final class PartnerFields {

    private PartnerFields() {}

    /**
     * Checks that each of these is a text with something in it.
     *
     * @throws PartnerException INVALID_REQUEST that names every field that is not
     */
    public static void requireTexts(JsonNode data, String... fields) {
        List<PartnerError.Detail> missing = Stream.of(fields)
            .filter(field -> PartnerMessages.text(data, field) == null)
            .map(field -> new PartnerError.Detail(field, "Is required")).toList();
        if (!missing.isEmpty()) {
            throw new PartnerException(new PartnerError(PartnerError.INVALID_REQUEST, "The request is not valid", missing));
        }
    }

    /**
     * Reads the bookingRef, which has to be there (requireTexts).
     *
     * @throws PartnerException NOT_FOUND when we never gave out such a reference
     */
    public static ShardedId bookingRef(JsonNode data) {
        try {
            return ShardedId.valueOf(data.get("bookingRef").stringValue());
        } catch (IllegalArgumentException ex) {
            throw PartnerException.unknownBooking();
        }
    }
}
