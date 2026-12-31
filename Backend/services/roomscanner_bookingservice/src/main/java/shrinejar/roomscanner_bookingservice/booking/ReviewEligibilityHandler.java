package shrinejar.roomscanner_bookingservice.booking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.booking.dto.ReviewEligibility;
import shrinejar.roomscanner_bookingservice.booking.dto.ReviewEligibility.Reason;
import shrinejar.roomscanner_bookingservice.booking.model.ReviewedStay;
import shrinejar.roomscanner_bookingservice.partner.PartnerError;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequest;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequestHandler;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.JsonNode;

/** Answers whether a customer may review a stay: it is theirs, it was approved, and its first day has started. */
@Component
class ReviewEligibilityHandler implements PartnerRequestHandler {

    private final BookingRepository bookingRepository;
    private final Clock clock;

    ReviewEligibilityHandler(BookingRepository bookingRepository, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.clock = clock;
    }

    @Override
    public String operation() {
        return "booking.eligibility.get";
    }

    @Override
    public short shardOf(JsonNode data) {
        return readBookingRef(data).shardId();
    }

    // The answer changes with time: the stay starts, or is cancelled
    @Override
    public boolean isRead() {
        return true;
    }

    @Override
    public ReviewEligibility handle(short shardId, PartnerRequest request) {
        ShardedId bookingRef = readBookingRef(request.data());
        ReviewedStay stay = bookingRepository.findReviewedStay(shardId, bookingRef.id())
            .filter(found -> ShardedId.of(found.providerId(), bookingRef.id()).equals(bookingRef))   // with another bucket it is not this booking's
            .orElseThrow(ReviewEligibilityHandler::unknownBooking);

        // CP gets both IDs back exactly as it wrote them
        String customerId = request.data().get("customerId").stringValue();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Reason reason = findReason(stay, customerId, now);
        return new ReviewEligibility(request.data().get("bookingRef").stringValue(), customerId, stay.providerId(), reason == null,
            stay.checkIn(), stay.timeZone(), reason, now);
    }

    // Null when nothing speaks against a review
    private static Reason findReason(ReviewedStay stay, String customerId, Instant now) {
        if (!stay.guestId().equalsIgnoreCase(customerId)) {
            return Reason.NOT_OWNER;
        }
        if (stay.status() == BookingStatus.CANCELLED) {
            return Reason.BOOKING_CANCELLED;
        }
        if (stay.status() != BookingStatus.CONFIRMED) {
            return Reason.NOT_CONFIRMED;
        }
        // From midnight of the first day where the room is
        LocalDate today = LocalDate.ofInstant(now, ZoneId.of(stay.timeZone()));
        return today.isBefore(stay.checkIn()) ? Reason.STAY_NOT_STARTED : null;
    }

    private static ShardedId readBookingRef(JsonNode data) {
        List<PartnerError.Detail> missing = Stream.of("bookingRef", "customerId")
            .filter(field -> data.path(field).asString("").isBlank() || !data.get(field).isString())
            .map(field -> new PartnerError.Detail(field, "Is required")).toList();
        if (!missing.isEmpty()) {
            throw new PartnerException(new PartnerError(PartnerError.INVALID_REQUEST, "The request is not valid", missing));
        }
        try {
            return ShardedId.valueOf(data.get("bookingRef").stringValue());
        } catch (IllegalArgumentException ex) {
            throw unknownBooking();   // we never gave out such a reference
        }
    }

    private static PartnerException unknownBooking() {
        return new PartnerException(PartnerError.NOT_FOUND, "There is no such booking");
    }
}
