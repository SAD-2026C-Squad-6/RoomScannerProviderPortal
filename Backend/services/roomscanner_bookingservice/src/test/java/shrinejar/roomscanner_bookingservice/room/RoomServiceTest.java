package shrinejar.roomscanner_bookingservice.room;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import shrinejar.roomscanner_bookingservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_bookingservice.room.dto.RoomCreatedMessage;
import shrinejar.roomscanner_bookingservice.room.dto.RoomSellableMessage;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;

@ExtendWith(MockitoExtension.class)
class RoomServiceTest {

    private static final short SHARD = 1;
    private static final UUID ROOM_ID = UUID.randomUUID();

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private OutboxExternalApi outboxExternalApi;

    @Mock
    private PlatformTransactionManager transactionManager;

    private void putOnSale(RoomCreatedMessage event) {
        new RoomService(roomRepository, outboxExternalApi, Map.of(SHARD, transactionManager)).putOnSale(SHARD, event);
    }

    private static RoomCreatedMessage event(long nightlyPrice, String currency, int quantity) {
        return new RoomCreatedMessage(ROOM_ID, UUID.randomUUID(), UUID.randomUUID(), "Australia/Sydney",
            nightlyPrice, currency, quantity, null, OffsetDateTime.now());
    }

    private void verifyAnswer(boolean accepted, String reason) {
        verify(outboxExternalApi).record(SHARD, Topics.ROOM_SELLABLE, ROOM_ID.toString(),
            new RoomSellableMessage(ROOM_ID, accepted, reason));
    }

    @Test
    void savesTheRoomAndAcceptsIt() {
        RoomCreatedMessage event = event(0, "USD", 1);   // the Catalogue allows a price of 0

        putOnSale(event);

        verify(roomRepository).insertIfNew(SHARD, event);
        verifyAnswer(true, null);
    }

    @ParameterizedTest
    @CsvSource({
        "-1, USD, 1, The price per night cannot be below 0.",
        "5000, VND, 1, The price must be in USD.",
        "5000, USD, 0, There must be at least 1 of this room to sell."})
    void refusesARoomItCannotSellAndTellsTheProviderWhy(long nightlyPrice, String currency, int quantity, String reason) {
        putOnSale(event(nightlyPrice, currency, quantity));

        verify(roomRepository, never()).insertIfNew(anyShort(), any());
        verifyAnswer(false, reason);
    }
}
