package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.booking.model.CancelledBookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.payout.PayoutExternalApi;
import shrinejar.roomscanner_bookingservice.room.RoomClosedEvent;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;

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
    private RoomExternalApi roomExternalApi;

    @Mock
    private InventoryExternalApi inventoryExternalApi;

    @Mock
    private OutcomeExternalApi outcomeExternalApi;

    @Mock
    private PayoutExternalApi payoutExternalApi;

    private CancellationService cancellationService;

    @BeforeEach
    void setUp() {
        cancellationService = serviceAt(NOW);
    }

    private CancellationService serviceAt(OffsetDateTime now) {
        return new CancellationService(bookingRepository, roomExternalApi, inventoryExternalApi, outcomeExternalApi, payoutExternalApi,
            Clock.fixed(now.toInstant(), ZoneOffset.UTC));
    }

    private static BookingModel waiting(String cpOrderId, int roomQuantity) {
        return booking(cpOrderId, roomQuantity, BookingStatus.PENDING_APPROVAL);
    }

    private static BookingModel booking(String cpOrderId, int roomQuantity, BookingStatus status) {
        return new BookingModel(UUID.randomUUID(), PROVIDER_ID, ROOM_ID, UUID.randomUUID(), UUID.randomUUID(), CHECK_IN,
            CHECK_IN.plusDays(2), roomQuantity, 2, 0, false, 10_000, null, null, 0, 20_000, "USD", "guest-1", "Lan Tran",
            cpOrderId, "pi_" + cpOrderId, 20_000, "USD", status, null);
    }

    // In Ho Chi Minh City, where the stay starts at 17:00 UTC the day before
    private BookingModel saved(BookingStatus status) {
        BookingModel booking = booking("order-1", 2, status);
        when(bookingRepository.find(SHARD, booking.bookingId())).thenReturn(Optional.of(booking));
        when(roomExternalApi.lock(SHARD, PROVIDER_ID, ROOM_ID)).thenReturn(Optional.of(new RoomModel(ROOM_ID, PROVIDER_ID,
            UUID.randomUUID(), "Asia/Ho_Chi_Minh", 10_000, "USD", 5, null, RoomStatus.ON_SALE)));
        when(bookingRepository.lock(SHARD, booking.bookingId())).thenReturn(booking);
        return booking;
    }

    private void verifyDeclined(BookingModel booking, int version) {
        verify(inventoryExternalApi).release(SHARD, ROOM_ID, CHECK_IN, CHECK_IN.plusDays(2), booking.roomQuantity());
        // The cancellation is told before the return, so it has the earlier version
        InOrder told = inOrder(outcomeExternalApi, payoutExternalApi);
        // CP knows only CUSTOMER and RECEPTIONIST
        told.verify(outcomeExternalApi).record(SHARD, new BookingOutcome(PROVIDER_ID, booking.bookingId(), booking.cpOrderId(), version,
            BookingStatus.CANCELLED, "RECEPTIONIST", null, booking.paymentReference(), NOW));
        told.verify(payoutExternalApi).giveBackAndTell(SHARD, booking.bookingId());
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

        verifyNoInteractions(inventoryExternalApi, outcomeExternalApi, payoutExternalApi);
    }

    @Test
    void theReceptionistsCancellationLocksTheRoomFirstThenFreesItAndTellsCp() {
        BookingModel booking = saved(BookingStatus.CONFIRMED);
        when(bookingRepository.cancel(SHARD, booking.bookingId(), CancelledBy.PROVIDER, "Closed for repairs.", NOW)).thenReturn(3);

        assertThat(cancellationService.cancelForProvider(SHARD, booking.bookingId(), "Closed for repairs.")).isTrue();

        InOrder steps = inOrder(roomExternalApi, bookingRepository);
        steps.verify(roomExternalApi).lock(SHARD, PROVIDER_ID, ROOM_ID);
        steps.verify(bookingRepository).lock(SHARD, booking.bookingId());
        steps.verify(bookingRepository).cancel(SHARD, booking.bookingId(), CancelledBy.PROVIDER, "Closed for repairs.", NOW);
        verifyDeclined(booking, 3);
    }

    @ParameterizedTest
    @CsvSource({
        // The last second before the first day where the room is, and its start
        "CONFIRMED, 2027-01-31T16:59:59Z, true",
        "CONFIRMED, 2027-01-31T17:00:00Z, false",
        // A request can always be declined: nobody has answered the guest yet
        "PENDING_APPROVAL, 2027-02-20T00:00:00Z, true",
        "CANCELLED, 2027-01-10T00:00:00Z, false"})
    void aConfirmedStayIsCancelledOnlyBeforeItsFirstDay(BookingStatus status, OffsetDateTime now, boolean cancelled) {
        BookingModel booking = saved(status);

        assertThat(serviceAt(now).cancelForProvider(SHARD, booking.bookingId(), null)).isEqualTo(cancelled);

        if (!cancelled) {
            verify(bookingRepository, never()).cancel(anyShort(), any(), any(), any(), any());
            verifyNoInteractions(inventoryExternalApi, outcomeExternalApi, payoutExternalApi);
        }
    }

    private static ShardedId bookingRef(BookingModel booking) {
        return ShardedId.of(PROVIDER_ID, booking.bookingId());
    }

    private static void refused(String code, ThrowingCallable cancellation) {
        assertThatExceptionOfType(PartnerException.class).isThrownBy(cancellation)
            .satisfies(ex -> assertThat(ex.error().code()).isEqualTo(code));
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"PENDING_APPROVAL", "CONFIRMED"})
    void theCustomersCancellationFreesTheRoomsAndIsToldOnlyInTheReply(BookingStatus status) {
        BookingModel booking = saved(status);
        CancelledBookingModel cancelled = new CancelledBookingModel(booking.bookingId(), PROVIDER_ID, CancelledBy.CUSTOMER, NOW, "pi_order-1", 20_000, "USD",
            PayoutStatus.PENDING, null, null, 3);
        when(bookingRepository.cancel(SHARD, booking.bookingId(), CancelledBy.CUSTOMER, "Flight cancelled", NOW)).thenReturn(3);
        when(bookingRepository.findCancelled(SHARD, booking.bookingId())).thenReturn(cancelled);

        assertThat(cancellationService.cancelForCustomer(SHARD, bookingRef(booking), "order-1", "GUEST-1", "Flight cancelled")).isEqualTo(cancelled);

        verify(inventoryExternalApi).release(SHARD, ROOM_ID, CHECK_IN, CHECK_IN.plusDays(2), 2);
        verify(payoutExternalApi).giveBack(SHARD, booking.bookingId());
        verifyNoInteractions(outcomeExternalApi);
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"PENDING_APPROVAL", "CONFIRMED"})
    void onceTheFirstDayHasStartedTheCustomerCannotCancel(BookingStatus status) {
        BookingModel booking = saved(status);
        CancellationService onTheFirstDay = serviceAt(OffsetDateTime.parse("2027-01-31T17:00:00Z"));

        refused("CANCELLATION_CLOSED", () -> onTheFirstDay.cancelForCustomer(SHARD, bookingRef(booking), "order-1", "guest-1", null));

        verify(bookingRepository, never()).cancel(anyShort(), any(), any(), any(), any());
        verifyNoInteractions(inventoryExternalApi, payoutExternalApi);
    }

    // Even after the first day has started: it was cancelled in time
    @Test
    void aBookingThatIsAlreadyCancelledStaysAsItIs() {
        BookingModel booking = saved(BookingStatus.CANCELLED);
        CancelledBookingModel cancelled = new CancelledBookingModel(booking.bookingId(), PROVIDER_ID, CancelledBy.PROVIDER, NOW, "pi_order-1", 20_000, "USD",
            PayoutStatus.PENDING, null, null, 3);
        when(bookingRepository.findCancelled(SHARD, booking.bookingId())).thenReturn(cancelled);

        assertThat(serviceAt(OffsetDateTime.parse("2027-02-01T00:00:00Z")).cancelForCustomer(SHARD, bookingRef(booking), "order-1", "guest-1", "Late"))
            .isEqualTo(cancelled);

        verify(bookingRepository, never()).cancel(anyShort(), any(), any(), any(), any());
        verifyNoInteractions(inventoryExternalApi, outcomeExternalApi, payoutExternalApi);
    }

    @Test
    void onlyTheCustomersOwnBookingIsFound() {
        BookingModel booking = booking("order-1", 1, BookingStatus.CONFIRMED);
        BookingModel rejected = booking("order-2", 1, BookingStatus.REJECTED);
        when(bookingRepository.find(SHARD, booking.bookingId())).thenReturn(Optional.of(booking));
        when(bookingRepository.find(SHARD, rejected.bookingId())).thenReturn(Optional.of(rejected));
        ShardedId otherBucket = new ShardedId((bookingRef(booking).bucket() + 1) % 64, booking.bookingId());

        refused("NOT_FOUND", () -> cancellationService.cancelForCustomer(SHARD, bookingRef(booking), "order-1", "guest-2", null));
        refused("NOT_FOUND", () -> cancellationService.cancelForCustomer(SHARD, bookingRef(booking), "order-9", "guest-1", null));
        refused("NOT_FOUND", () -> cancellationService.cancelForCustomer(SHARD, otherBucket, "order-1", "guest-1", null));
        refused("NOT_FOUND", () -> cancellationService.cancelForCustomer(SHARD, bookingRef(rejected), "order-2", "guest-1", null));
        refused("NOT_FOUND", () -> cancellationService.cancelForCustomer(SHARD, ShardedId.of(PROVIDER_ID, UUID.randomUUID()), "order-1", "guest-1", null));
        verifyNoInteractions(roomExternalApi, inventoryExternalApi);
    }
}
