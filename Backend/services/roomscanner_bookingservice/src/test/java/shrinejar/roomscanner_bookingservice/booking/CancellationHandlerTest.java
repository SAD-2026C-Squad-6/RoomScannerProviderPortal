package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_bookingservice.booking.model.CancelledBookingModel;
import shrinejar.roomscanner_bookingservice.partner.PartnerError;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.partner.PartnerRequest;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class CancellationHandlerTest {

    private static final UUID PROVIDER = UUID.fromString("7e9b81f4-2b89-4888-acc1-923a5d5261b2");   // bucket 52, on shard 1
    private static final UUID BOOKING_ID = UUID.fromString("3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f");
    private static final String BOOKING_REF = "52-" + BOOKING_ID;
    private static final String ORDER = "89105267-fc78-5eed-98e4-85e09ed719ae";
    private static final String CUSTOMER = "457dc4b2-c157-57ca-8516-15ec868bbb99";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Mock
    private CancellationService cancellationService;

    @InjectMocks
    private CancellationHandler handler;

    private JsonNode data(String bookingRef, String cpOrderId, String customerId, String reason) {
        return jsonMapper.createObjectNode().put("bookingRef", bookingRef).put("cpOrderId", cpOrderId).put("customerId", customerId).put("reason", reason);
    }

    private static PartnerRequest request(JsonNode data) {
        return new PartnerRequest("m-1", "c-1", null, data);
    }

    // The contract's example, with the longer reference this service gives out
    @Test
    void theReplyIsTheContractsExample() {
        when(cancellationService.cancelForCustomer((short) 1, ShardedId.valueOf(BOOKING_REF), ORDER, CUSTOMER, null))
            .thenReturn(new CancelledBookingModel(BOOKING_ID, PROVIDER, CancelledBy.CUSTOMER, OffsetDateTime.parse("2027-03-20T09:10:00.000123+07:00"),
                "pi_01HQd90X", 12_600, "USD", PayoutStatus.PENDING, null, null, 3));

        String reply = jsonMapper.writeValueAsString(handler.handle((short) 1, request(data(BOOKING_REF, ORDER, CUSTOMER, null))));

        assertThat(jsonMapper.readTree(reply))
            .isEqualTo(jsonMapper.readTree("""
                {"bookingRef": "%s", "bookingStatus": "CANCELLED", "cancelledBy": "CUSTOMER", "cancelledAt": "2027-03-20T02:10:00Z",
                 "originalPaymentRef": "pi_01HQd90X", "version": 3,
                 "returnPayout": {"payoutRef": null, "status": "PENDING", "amount": {"amount": 12600, "currency": "USD"}, "failureReason": null}}
                """.formatted(BOOKING_REF)));
    }

    @Test
    void itIsAChangeSoTheSameRequestAgainGetsTheSavedReply() {
        assertThat(handler.operation()).isEqualTo("booking.cancel");
        assertThat(handler.isRead()).isFalse();
    }

    @Test
    void theReferenceLeadsToTheShard() {
        assertThat(handler.shardOf(data(BOOKING_REF, ORDER, CUSTOMER, null))).isEqualTo((short) 1);
        assertThat(handler.shardOf(data("3-" + BOOKING_ID, ORDER, CUSTOMER, null))).isEqualTo((short) 0);
    }

    @ParameterizedTest
    @CsvSource({"'', order, customer, bookingRef", "ref, '', customer, cpOrderId", "ref, order, '', customerId"})
    void aRequestWithoutAllThreeIdsIsNotValid(String bookingRef, String cpOrderId, String customerId, String missing) {
        assertThatExceptionOfType(PartnerException.class).isThrownBy(() -> handler.handle((short) 1, request(data(bookingRef, cpOrderId, customerId, null))))
            .satisfies(ex -> {
                assertThat(ex.error().code()).isEqualTo("INVALID_REQUEST");
                assertThat(ex.error().details()).extracting(PartnerError.Detail::field).containsExactly(missing);
            });
        verifyNoInteractions(cancellationService);
    }

    @Test
    void aReasonHasAtMost500Characters() {
        assertThatExceptionOfType(PartnerException.class)
            .isThrownBy(() -> handler.handle((short) 1, request(data(BOOKING_REF, ORDER, CUSTOMER, "a".repeat(501)))))
            .satisfies(ex -> assertThat(ex.error().details()).extracting(PartnerError.Detail::field).containsExactly("reason"));
        verifyNoInteractions(cancellationService);
    }
}
