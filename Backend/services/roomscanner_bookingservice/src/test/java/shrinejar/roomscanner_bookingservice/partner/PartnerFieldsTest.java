package shrinejar.roomscanner_bookingservice.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class PartnerFieldsTest {

    private static final String BOOKING_REF = "52-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f";

    private static JsonNode data(String json) {
        return JsonMapper.builder().build().readTree(json);
    }

    @Test
    void everyMissingFieldIsNamedAtOnce() {
        JsonNode data = data("{\"cpOrderId\": \"order-1\", \"customerId\": 5, \"bookingRef\": \" \", \"other\": null}");

        assertThatExceptionOfType(PartnerException.class)
            .isThrownBy(() -> PartnerFields.requireTexts(data, "bookingRef", "cpOrderId", "customerId", "other", "missing"))
            .satisfies(ex -> {
                assertThat(ex.error().code()).isEqualTo("INVALID_REQUEST");
                assertThat(ex.error().details()).extracting(PartnerError.Detail::field)
                    .containsExactly("bookingRef", "customerId", "other", "missing");
            });
        assertThatCode(() -> PartnerFields.requireTexts(data, "cpOrderId")).doesNotThrowAnyException();
    }

    @Test
    void anOptionalTextIsTrimmedAndNullWhenThereIsNone() {
        assertThat(PartnerFields.optionalText(data("{\"reason\": \" Flight cancelled \"}"), "reason", 16)).isEqualTo("Flight cancelled");
        for (String none : new String[] {"{}", "{\"reason\": null}", "{\"reason\": \"  \"}"}) {
            assertThat(PartnerFields.optionalText(data(none), "reason", 16)).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"reason\": \"Flight cancelled!\"}", "{\"reason\": 5}", "{\"reason\": {}}"})
    void anOptionalTextThatIsTooLongOrNoTextIsRefused(String json) {
        assertThatExceptionOfType(PartnerException.class).isThrownBy(() -> PartnerFields.optionalText(data(json), "reason", 16))
            .satisfies(ex -> assertThat(ex.error().details()).extracting(PartnerError.Detail::field).containsExactly("reason"));
    }

    @Test
    void aBookingRefLeadsToItsShard() {
        assertThat(PartnerFields.bookingRef(data("{\"bookingRef\": \"" + BOOKING_REF + "\"}"))).hasToString(BOOKING_REF)
            .satisfies(bookingRef -> assertThat(bookingRef.shardId()).isEqualTo((short) 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"BK-10475", "17-3f9a0b27c4e1", "64-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f"})
    void aBookingRefThatIsNotOursIsAnUnknownBooking(String bookingRef) {
        assertThatExceptionOfType(PartnerException.class)
            .isThrownBy(() -> PartnerFields.bookingRef(data("{\"bookingRef\": \"" + bookingRef + "\"}")))
            .satisfies(ex -> assertThat(ex.error().code()).isEqualTo("NOT_FOUND"));
    }
}
