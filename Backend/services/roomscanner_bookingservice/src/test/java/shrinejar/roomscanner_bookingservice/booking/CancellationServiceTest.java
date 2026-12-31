package shrinejar.roomscanner_bookingservice.booking;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.room.RoomClosedEvent;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;

@ExtendWith(MockitoExtension.class)
class CancellationServiceTest {

    private static final short SHARD = 1;
    private static final UUID PROVIDER_ID = UUID.randomUUID();
    private static final UUID ROOM_ID = UUID.randomUUID();
    private static final LocalDate CHECK_IN = LocalDate.of(2027, 2, 1);
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2027-01-10T03:00:00Z");

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private InventoryExternalApi inventoryExternalApi;

    @Mock
    private OutcomeExternalApi outcomeExternalApi;

    private CancellationService cancellationService;

    @BeforeEach
    void setUp() {
        cancellationService = new CancellationService(bookingRepository, inventoryExternalApi, outcomeExternalApi,
            Clock.fixed(NOW.toInstant(), ZoneOffset.UTC));
    }

    private static BookingModel waiting(String cpOrderId, int roomQuantity) {
        return new BookingModel(UUID.randomUUID(), PROVIDER_ID, ROOM_ID, UUID.randomUUID(), UUID.randomUUID(), CHECK_IN,
            CHECK_IN.plusDays(2), roomQuantity, 2, 0, false, 10_000, null, null, 0, 20_000, "USD", "guest-1", "Lan Tran",
            cpOrderId, "pi_" + cpOrderId, 20_000, "USD", BookingStatus.PENDING_APPROVAL, null);
    }

    private void verifyDeclined(BookingModel booking, int version) {
        verify(inventoryExternalApi).release(SHARD, ROOM_ID, CHECK_IN, CHECK_IN.plusDays(2), booking.roomQuantity());
        // CP knows only CUSTOMER and RECEPTIONIST
        verify(outcomeExternalApi).record(SHARD, new BookingOutcome(PROVIDER_ID, booking.bookingId(), booking.cpOrderId(), version,
            BookingStatus.CANCELLED, "RECEPTIONIST", null, booking.paymentReference(), NOW));
    }

    @Test
    void everyWaitingRequestOfAClosedRoomGivesItsRoomsBackAndIsToldToCp() {
        BookingModel first = waiting("order-1", 1);
        BookingModel second = waiting("order-2", 2);
        when(bookingRepository.lockWaiting(SHARD, ROOM_ID)).thenReturn(List.of(first, second));
        when(bookingRepository.cancel(eq(SHARD), eq(first.bookingId()), eq(CancelledBy.SYSTEM), anyString(), eq(NOW))).thenReturn(2);
        when(bookingRepository.cancel(eq(SHARD), eq(second.bookingId()), eq(CancelledBy.SYSTEM), anyString(), eq(NOW))).thenReturn(5);

        cancellationService.declineWaiting(new RoomClosedEvent(SHARD, ROOM_ID));

        verifyDeclined(first, 2);
        verifyDeclined(second, 5);
    }

    @Test
    void nothingHappensWhenNoRequestIsWaiting() {
        when(bookingRepository.lockWaiting(SHARD, ROOM_ID)).thenReturn(List.of());

        cancellationService.declineWaiting(new RoomClosedEvent(SHARD, ROOM_ID));

        verifyNoInteractions(inventoryExternalApi, outcomeExternalApi);
    }
}
