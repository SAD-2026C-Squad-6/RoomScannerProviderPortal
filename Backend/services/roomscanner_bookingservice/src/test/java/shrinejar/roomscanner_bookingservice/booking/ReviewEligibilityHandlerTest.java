package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_bookingservice.booking.dto.ReviewEligibility;
import shrinejar.roomscanner_bookingservice.booking.model.ReviewedStay;
import shrinejar.roomscanner_bookingservice.partner.PartnerError;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequest;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class ReviewEligibilityHandlerTest {

    private static final UUID PROVIDER = UUID.fromString("7e9b81f4-2b89-4888-acc1-923a5d5261b2");   // bucket 52, on shard 1
    private static final UUID BOOKING_ID = UUID.fromString("3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f");
    private static final String BOOKING_REF = "52-" + BOOKING_ID;
    private static final String CUSTOMER = "457dc4b2-c157-57ca-8516-15ec868bbb99";
    private static final LocalDate CHECK_IN = LocalDate.of(2027, 4, 12);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Mock
    private BookingRepository bookingRepository;

    private ReviewEligibilityHandler handlerAt(String now) {
        return new ReviewEligibilityHandler(bookingRepository, Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
    }

    private static String data(String bookingRef, String customerId) {
        return "{\"bookingRef\": \"" + bookingRef + "\", \"customerId\": \"" + customerId + "\"}";
    }

    private PartnerRequest request(String data) {
        return new PartnerRequest("m-1", "c-1", null, jsonMapper.readTree(data));
    }

    private void saved(BookingStatus status, String timeZone) {
        when(bookingRepository.findReviewedStay((short) 1, BOOKING_ID))
            .thenReturn(Optional.of(new ReviewedStay(PROVIDER, CUSTOMER, status, CHECK_IN, timeZone)));
    }

    private void refused(String data, String code) {
        assertThatExceptionOfType(PartnerException.class).isThrownBy(() -> handlerAt("2027-04-12T03:00:00Z").handle((short) 1, request(data)))
            .satisfies(ex -> assertThat(ex.error().code()).isEqualTo(code));
    }

    @Test
    void theSameRequestAgainIsCheckedAgain() {
        assertThat(handlerAt("2027-04-12T03:00:00Z").isRead()).isTrue();
    }

    @Test
    void theAnswerIsTheContractsExample() {
        saved(BookingStatus.CONFIRMED, "Asia/Ho_Chi_Minh");

        ReviewEligibility answer = handlerAt("2027-04-12T03:00:00Z").handle((short) 1, request(data(BOOKING_REF, CUSTOMER)));

        // null fields included: CP refuses a review when one is left out
        assertThat(jsonMapper.<JsonNode>valueToTree(answer)).isEqualTo(jsonMapper.readTree("""
            {"bookingRef": "%s", "customerId": "%s", "providerId": "%s", "eligible": true, "eligibleFrom": "2027-04-12",
             "timeZone": "Asia/Ho_Chi_Minh", "reason": null, "checkedAt": "2027-04-12T03:00:00Z"}
            """.formatted(BOOKING_REF, CUSTOMER, PROVIDER)));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        // The last second before midnight where the room is, and midnight
        "2027-04-11T16:59:59Z, Asia/Ho_Chi_Minh, STAY_NOT_STARTED",
        "2027-04-11T17:00:00Z, Asia/Ho_Chi_Minh, null",
        "2027-04-12T06:59:59Z, America/Los_Angeles, STAY_NOT_STARTED",
        "2027-04-12T07:00:00Z, America/Los_Angeles, null",
        // Long after the stay
        "2027-09-01T00:00:00Z, Asia/Ho_Chi_Minh, null"})
    void aStayCanBeReviewedFromMidnightOfItsFirstDayWhereTheRoomIs(String now, String timeZone, ReviewEligibility.Reason reason) {
        saved(BookingStatus.CONFIRMED, timeZone);

        ReviewEligibility answer = handlerAt(now).handle((short) 1, request(data(BOOKING_REF, CUSTOMER)));

        assertThat(answer.reason()).isEqualTo(reason);
        assertThat(answer.eligible()).isEqualTo(reason == null);
    }

    @ParameterizedTest
    @CsvSource({
        "CONFIRMED, 11111111-c157-57ca-8516-15ec868bbb99, NOT_OWNER",
        "CANCELLED, 11111111-c157-57ca-8516-15ec868bbb99, NOT_OWNER",
        "CANCELLED, 457dc4b2-c157-57ca-8516-15ec868bbb99, BOOKING_CANCELLED",
        "PENDING_APPROVAL, 457dc4b2-c157-57ca-8516-15ec868bbb99, NOT_CONFIRMED"})
    void sayWhyNotAndStillFillEveryOtherField(BookingStatus status, String customerId, ReviewEligibility.Reason reason) {
        saved(status, "Asia/Ho_Chi_Minh");

        assertThat(handlerAt("2027-04-20T00:00:00Z").handle((short) 1, request(data(BOOKING_REF, customerId)))).isEqualTo(new ReviewEligibility(
            BOOKING_REF, customerId, PROVIDER, false, CHECK_IN, "Asia/Ho_Chi_Minh", reason, Instant.parse("2027-04-20T00:00:00Z")));
    }

    @Test
    void theReferenceLeadsToTheShard() {
        ReviewEligibilityHandler handler = handlerAt("2027-04-12T03:00:00Z");

        assertThat(handler.shardOf(jsonMapper.readTree(data(BOOKING_REF, CUSTOMER)))).isEqualTo((short) 1);
        assertThat(handler.shardOf(jsonMapper.readTree(data("3-" + BOOKING_ID, CUSTOMER)))).isEqualTo((short) 0);
    }

    @ParameterizedTest
    // Unknown, not one of ours, and the right booking with another provider's bucket
    @ValueSource(strings = {"52-11111111-c4e1-4d2a-8b6f-0a1b2c3d4e5f", "BK-10475", "17-3f9a0b27c4e1", "51-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f"})
    void anUnknownBookingIsNotFound(String bookingRef) {
        lenient().when(bookingRepository.findReviewedStay(anyShort(), any())).thenReturn(Optional.empty());
        lenient().when(bookingRepository.findReviewedStay((short) 1, BOOKING_ID))
            .thenReturn(Optional.of(new ReviewedStay(PROVIDER, CUSTOMER, BookingStatus.CONFIRMED, CHECK_IN, "Asia/Ho_Chi_Minh")));

        refused(data(bookingRef, CUSTOMER), PartnerError.NOT_FOUND);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"bookingRef\": 5, \"customerId\": \"c\"}", "{\"bookingRef\": \" \", \"customerId\": \"c\"}",
        "{\"bookingRef\": \"52-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f\", \"customerId\": null}"})
    void aRequestWithoutBothIdsIsNotValid(String data) {
        refused(data, PartnerError.INVALID_REQUEST);
    }
}
