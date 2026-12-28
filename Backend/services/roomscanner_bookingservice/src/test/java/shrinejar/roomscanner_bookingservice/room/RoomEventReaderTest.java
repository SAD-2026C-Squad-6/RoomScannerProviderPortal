package shrinejar.roomscanner_bookingservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import shrinejar.roomscanner_bookingservice.room.dto.RoomCreatedMessage;
import shrinejar.roomscanner_bookingservice.shared.kafka.InvalidMessageException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

class RoomEventReaderTest {

    // The example in InternalAPIListings.md
    private static final String ROOM_CREATED = """
        {
          "type": "room.created",
          "eventId": "a02ae9b4-3457-4e49-9587-d5e8a36996c5",
          "roomId": "15cead6d-a51a-4359-bdce-afa553fec0d3",
          "providerId": "11111111-1111-1111-1111-111111111111",
          "branchId": "e306d8d2-382e-4f81-b38e-9f89a058a6ea",
          "cityId": "VN-HCM",
          "timeZone": "Asia/Ho_Chi_Minh",
          "nightlyPrice": 12000,
          "currency": "USD",
          "startingQuantity": 3,
          "packageId": null,
          "occurredAt": "2026-12-16T15:33:39.519+07:00"
        }
        """;

    // Whole numbers refuse decimals, as in application.properties
    private final RoomEventReader reader = new RoomEventReader(
        JsonMapper.builder().disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).build());

    @Test
    void readsTheEventTheCatalogueSends() {
        assertThat(reader.readType(ROOM_CREATED)).isEqualTo("room.created");

        RoomCreatedMessage event = reader.readRoomCreated(ROOM_CREATED);

        assertThat(event.roomId()).isEqualTo(UUID.fromString("15cead6d-a51a-4359-bdce-afa553fec0d3"));
        assertThat(event.timeZone()).isEqualTo("Asia/Ho_Chi_Minh");
        assertThat(event.nightlyPrice()).isEqualTo(12000);
        assertThat(event.startingQuantity()).isEqualTo(3);
        assertThat(event.packageId()).isNull();
        assertThat(event.occurredAt().toInstant()).isEqualTo(OffsetDateTime.parse("2026-12-16T15:33:39.519+07:00").toInstant());
    }

    @ParameterizedTest
    @ValueSource(strings = {"roomId", "providerId", "branchId", "timeZone", "nightlyPrice", "currency", "startingQuantity", "occurredAt"})
    void refusesAnEventWithoutAFieldItNeeds(String field) {
        assertThatThrownBy(() -> reader.readRoomCreated(ROOM_CREATED.replace("\"" + field + "\"", "\"other\"")))
            .isInstanceOf(InvalidMessageException.class).hasMessage(field + " is missing");
    }

    @ParameterizedTest
    @CsvSource({"Asia/Ho_Chi_Minh, Asia/Saigon-City", "12000, 120.5", "15cead6d-a51a-4359-bdce-afa553fec0d3, room-1"})
    void refusesAWrongValue(String right, String wrong) {
        assertThatThrownBy(() -> reader.readRoomCreated(ROOM_CREATED.replace(right, wrong)))
            .isInstanceOf(InvalidMessageException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "{not json", "[]", "{\"type\": 5}", "{}"})
    void refusesAMessageThatIsNoEvent(String message) {
        assertThatThrownBy(() -> reader.readType(message)).isInstanceOf(InvalidMessageException.class);
    }
}
