package shrinejar.roomscanner_bookingservice.booking;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_bookingservice.booking.dto.ReviewEligibility;
import shrinejar.roomscanner_bookingservice.booking.dto.ReviewEligibility.Reason;
import shrinejar.roomscanner_bookingservice.booking.model.ReviewedStay;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.partner.PartnerFields;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequest;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequestHandler;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.RoomDate;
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
            .orElseThrow(PartnerException::unknownBooking);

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
        return RoomDate.hasStarted(stay.checkIn(), now, stay.timeZone()) ? null : Reason.STAY_NOT_STARTED;
    }

    private static ShardedId readBookingRef(JsonNode data) {
        PartnerFields.requireTexts(data, "bookingRef", "customerId");
        return PartnerFields.bookingRef(data);
    }
}
