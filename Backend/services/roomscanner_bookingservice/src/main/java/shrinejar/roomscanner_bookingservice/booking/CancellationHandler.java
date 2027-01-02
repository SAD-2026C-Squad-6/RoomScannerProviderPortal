package shrinejar.roomscanner_bookingservice.booking;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.booking.dto.CancellationReply;
import shrinejar.roomscanner_bookingservice.partner.PartnerFields;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequest;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequestHandler;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.JsonNode;

/** Cancels a booking when its customer asks for it on the Customer Portal. */
@Component
class CancellationHandler implements PartnerRequestHandler {

    private static final int MAX_REASON_LENGTH = 500;

    private final CancellationService cancellationService;

    CancellationHandler(CancellationService cancellationService) {
        this.cancellationService = cancellationService;
    }

    @Override
    public String operation() {
        return "booking.cancel";
    }

    @Override
    public short shardOf(JsonNode data) {
        return readBookingRef(data).shardId();
    }

    @Override
    public CancellationReply handle(short shardId, PartnerRequest request) {
        JsonNode data = request.data();
        ShardedId bookingRef = readBookingRef(data);
        String reason = PartnerFields.optionalText(data, "reason", MAX_REASON_LENGTH);
        return CancellationReply.of(cancellationService.cancelForCustomer(shardId, bookingRef,
            data.get("cpOrderId").stringValue(), data.get("customerId").stringValue(), reason));
    }

    private static ShardedId readBookingRef(JsonNode data) {
        PartnerFields.requireTexts(data, "bookingRef", "cpOrderId", "customerId");
        return PartnerFields.bookingRef(data);
    }
}
