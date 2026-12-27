package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.shared.event.RoomClosedMessage;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomSellableMessage;
import shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;
import tools.jackson.databind.json.JsonMapper;

/** Reading Booking and payment's room.sellable and room.closed; anything unclear is set aside rather than guessed. */
@ExtendWith(MockitoExtension.class)
class BookingReplyListenerTest {

    private static final UUID ROOM = UUID.fromString("15cead6d-a51a-4359-bdce-afa553fec0d3");

    @Mock
    private RoomLifecycleApi roomLifecycleApi;

    private BookingReplyListener listener;

    @BeforeEach
    void setUp() {
        listener = new BookingReplyListener(roomLifecycleApi, JsonMapper.builder().build());
    }

    private void receive(String value) {
        listener.onRoomSellable(new ConsumerRecord<>("provider.room.sellable", 0, 0L, ROOM.toString(), value));
    }

    private void receiveClosed(String value) {
        listener.onRoomClosed(new ConsumerRecord<>("provider.room.closed", 0, 0L, ROOM.toString(), value));
    }

    @Test
    void passesAnAcceptanceOnAndIgnoresFieldsItDoesNotNeed() {
        receive("""
            {"eventId": "e-1", "roomId": "%s", "accepted": true, "reason": null,
             "pricePerNight": {"amount": 5000, "currency": "USD"}, "occurredAt": "2026-12-17T09:00:00Z"}
            """.formatted(ROOM));

        verify(roomLifecycleApi).onRoomSellable(new RoomSellableMessage(ROOM, true, null));
    }

    @Test
    void passesARefusalOnWithBookingsReason() {
        receive("{\"roomId\": \"%s\", \"accepted\": false, \"reason\": \"Price below the minimum\"}"
            .formatted(ROOM));

        verify(roomLifecycleApi).onRoomSellable(new RoomSellableMessage(ROOM, false, "Price below the minimum"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"roomId\": \"15cead6d-a51a-4359-bdce-afa553fec0d3\"}",
        "{\"roomId\": \"15cead6d-a51a-4359-bdce-afa553fec0d3\", \"accepted\": \"yes\"}",
        "{\"roomId\": \"room-1\", \"accepted\": true}",
        "{\"accepted\": true}",
        "[1, 2]",
        "{not json",
        ""
    })
    void setsAsideAReplyItCannotApply(String value) {
        assertThatThrownBy(() -> receive(value)).isInstanceOf(InvalidMessageException.class);
        verifyNoInteractions(roomLifecycleApi);
    }

    @Test
    void passesARoomClosedOnWithItsRequest() {
        UUID request = UUID.randomUUID();
        receiveClosed("{\"roomId\": \"%s\", \"requestId\": \"%s\", \"closedAt\": \"2026-12-17T09:30:00Z\"}".formatted(ROOM, request));
        receiveClosed("{\"roomId\": \"%s\", \"requestId\": \"%s\"}".formatted(ROOM, request));

        verify(roomLifecycleApi).onRoomClosed(new RoomClosedMessage(ROOM, request, OffsetDateTime.parse("2026-12-17T09:30:00Z")));
        verify(roomLifecycleApi).onRoomClosed(new RoomClosedMessage(ROOM, request, null));   // the service takes now
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"roomId\": \"15cead6d-a51a-4359-bdce-afa553fec0d3\"}",
        "{\"roomId\": \"15cead6d-a51a-4359-bdce-afa553fec0d3\", \"requestId\": \"req-1\"}",
        "{\"roomId\": \"15cead6d-a51a-4359-bdce-afa553fec0d3\", \"requestId\": \"7e9b81f4-2b89-4888-acc1-923a5d5261b2\", \"closedAt\": \"yesterday\"}",
        ""
    })
    void setsAsideARoomClosedItCannotApply(String value) {
        assertThatThrownBy(() -> receiveClosed(value)).isInstanceOf(InvalidMessageException.class);
        verifyNoInteractions(roomLifecycleApi);
    }

    @Test
    void logsWithTheReplysEventId() {
        AtomicReference<String> seen = new AtomicReference<>();
        when(roomLifecycleApi.onRoomSellable(any())).thenAnswer(call -> {
            seen.set(Correlation.current());
            return true;
        });

        receive("{\"eventId\": \"bk-evt-9\", \"roomId\": \"%s\", \"accepted\": true}".formatted(ROOM));

        assertThat(seen).hasValue("bk-evt-9");
        assertThat(Correlation.current()).isNull();
    }
}
