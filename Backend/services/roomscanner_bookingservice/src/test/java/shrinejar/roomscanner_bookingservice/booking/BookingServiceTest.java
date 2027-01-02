package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.payout.PayoutExternalApi;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.RejectReason;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final short SHARD = 0;
    private static final UUID PROVIDER_ID = UUID.randomUUID();
    private static final UUID ROOM_ID = UUID.randomUUID();
    private static final LocalDate CHECK_IN = LocalDate.of(2027, 2, 1);
    private static final OffsetDateTime EXPIRES_AT = OffsetDateTime.parse("2027-01-10T14:15:00Z");
    private static final QuoteModel QUOTE = new QuoteModel(UUID.randomUUID(), PROVIDER_ID, ROOM_ID, CHECK_IN,
        CHECK_IN.plusDays(2), 1, 2, 1, true, 10_000, UUID.randomUUID(), "Winter Saver", 2_000, 18_000, "USD", EXPIRES_AT);

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private InventoryExternalApi inventoryExternalApi;

    @Mock
    private RoomExternalApi roomExternalApi;

    @Mock
    private OutcomeExternalApi outcomeExternalApi;

    @Mock
    private PayoutExternalApi payoutExternalApi;

    @Mock
    private PlatformTransactionManager transactionManager;

    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        bookingService = serviceAt(EXPIRES_AT.toInstant());
        lenient().when(inventoryExternalApi.findQuote(SHARD, PROVIDER_ID, QUOTE.quoteId())).thenReturn(Optional.of(QUOTE));
        lenient().when(roomExternalApi.lock(SHARD, PROVIDER_ID, ROOM_ID)).thenReturn(Optional.of(room(RoomStatus.ON_SALE)));
        lenient().when(inventoryExternalApi.hold(anyShort(), any(), any(), any(), anyInt())).thenReturn(true);
    }

    private BookingService serviceAt(Instant now) {
        return new BookingService(bookingRepository, inventoryExternalApi, roomExternalApi, outcomeExternalApi, payoutExternalApi,
            Map.of(SHARD, transactionManager), Clock.fixed(now, ZoneOffset.UTC));
    }

    private static RoomModel room(RoomStatus status) {
        return new RoomModel(ROOM_ID, PROVIDER_ID, UUID.randomUUID(), "Australia/Sydney", 10_000, "USD", 3, null, status);
    }

    private static BookingOrder order(long paid, String currency, OffsetDateTime orderedAt) {
        return new BookingOrder(PROVIDER_ID, QUOTE.quoteId(), "order-1", "pi_123", new Money(paid, currency), "guest-1", "Lan Tran", orderedAt);
    }

    private static BookingOrder order() {
        return order(18_000, "USD", EXPIRES_AT);   // the last moment of the quote still counts
    }

    private void verifyNothingHeld() {
        verify(inventoryExternalApi, never()).hold(anyShort(), any(), any(), any(), anyInt());
    }

    @Test
    void aPaidOrderHoldsItsRoomsAndWaitsForApproval() {
        BookingModel booking = bookingService.create(SHARD, order());

        assertThat(booking.status()).isEqualTo(BookingStatus.PENDING_APPROVAL);
        assertThat(booking.rejectReason()).isNull();
        assertThat(booking.totalAmount()).isEqualTo(18_000);
        assertThat(booking.discountAmount()).isEqualTo(2_000);
        assertThat(booking.adults()).isEqualTo(2);
        assertThat(booking.children()).isEqualTo(1);
        assertThat(booking.paymentReference()).isEqualTo("pi_123");
        assertThat(booking.guestName()).isEqualTo("Lan Tran");
        verify(inventoryExternalApi).hold(anyShort(), any(), any(), any(), anyInt());
        verify(bookingRepository).insert(SHARD, booking);
        verifyNoInteractions(outcomeExternalApi, payoutExternalApi);   // the reply tells CP
    }

    @Test
    void theSameOrderAgainGivesTheSameBooking() {
        BookingModel first = bookingService.create(SHARD, order());
        when(bookingRepository.findByPaymentReference(SHARD, PROVIDER_ID, "pi_123")).thenReturn(Optional.of(first));

        // Even when the quote has expired since
        assertThat(bookingService.create(SHARD, order(18_000, "USD", EXPIRES_AT.plusHours(1)))).isEqualTo(first);

        verify(bookingRepository).insert(anyShort(), any());
        verify(inventoryExternalApi).hold(anyShort(), any(), any(), any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({
        "18000, USD, 1, QUOTE_EXPIRED",
        "17999, USD, 0, WRONG_AMOUNT",
        "18001, USD, 0, WRONG_AMOUNT",
        "18000, VND, 0, WRONG_AMOUNT"})
    void aPaidOrderThatCannotBeBookedIsKeptAsRejectedSoItCanBePaidBack(long paid, String currency, int secondsLate, RejectReason reason) {
        BookingModel booking = bookingService.create(SHARD, order(paid, currency, EXPIRES_AT.plusSeconds(secondsLate)));

        assertThat(booking.status()).isEqualTo(BookingStatus.REJECTED);
        assertThat(booking.rejectReason()).isEqualTo(reason);
        assertThat(booking.paidAmount()).isEqualTo(paid);
        assertThat(booking.paidCurrency()).isEqualTo(currency);
        verify(bookingRepository).insert(SHARD, booking);
        verifyNothingHeld();
    }

    @Test
    void aPaidOrderIsRejectedWhenTheRoomsWereSoldMeanwhileAndTheMoneyGoesBack() {
        when(inventoryExternalApi.hold(anyShort(), any(), any(), any(), anyInt())).thenReturn(false);

        BookingModel booking = bookingService.create(SHARD, order());

        assertThat(booking.rejectReason()).isEqualTo(RejectReason.SOLD_OUT);
        InOrder steps = inOrder(bookingRepository, outcomeExternalApi, payoutExternalApi);
        steps.verify(bookingRepository).insert(SHARD, booking);
        steps.verify(outcomeExternalApi).record(SHARD, new BookingOutcome(PROVIDER_ID, null, "order-1", 1, BookingStatus.REJECTED, null,
            "INSUFFICIENT_AVAILABILITY", "pi_123", EXPIRES_AT));
        steps.verify(payoutExternalApi).giveBackAndTell(SHARD, booking.bookingId());
    }

    @Test
    void aPaidOrderIsRejectedWhenTheRoomWasClosedMeanwhile() {
        when(roomExternalApi.lock(SHARD, PROVIDER_ID, ROOM_ID)).thenReturn(Optional.of(room(RoomStatus.CLOSED)));

        assertThat(bookingService.create(SHARD, order()).rejectReason()).isEqualTo(RejectReason.OFF_SALE);
        verifyNothingHeld();
    }

    @Test
    void aSecondPaymentForABookedQuoteIsRejected() {
        when(bookingRepository.isQuoteBooked(SHARD, QUOTE.quoteId())).thenReturn(true);

        assertThat(bookingService.create(SHARD, order()).rejectReason()).isEqualTo(RejectReason.QUOTE_USED);
        verifyNothingHeld();
    }

    // The stay ends on 3 February in Sydney, which starts while it is still the 2nd in UTC
    @ParameterizedTest
    @CsvSource({
        "2027-02-02T12:59:59Z, PENDING_APPROVAL,",
        "2027-02-02T13:00:00Z, REJECTED, STAY_OVER",
        "2027-03-01T00:00:00Z, REJECTED, STAY_OVER"})
    void anOrderReadAfterCheckOutInTheRoomsTimeZoneIsRejected(Instant now, BookingStatus status, RejectReason reason) {
        BookingModel booking = serviceAt(now).create(SHARD, order());

        assertThat(booking.status()).isEqualTo(status);
        assertThat(booking.rejectReason()).isEqualTo(reason);
    }

    @Test
    void anOrderForAnUnknownQuoteIsRefusedAndNotKept() {
        when(inventoryExternalApi.findQuote(SHARD, PROVIDER_ID, QUOTE.quoteId())).thenReturn(Optional.empty());

        assertThatExceptionOfType(PartnerException.class).isThrownBy(() -> bookingService.create(SHARD, order()))
            .satisfies(ex -> assertThat(ex.error().code()).isEqualTo("NOT_FOUND"));
        verify(bookingRepository, never()).insert(anyShort(), any());
    }

    @Test
    void aPaymentAlreadyUsedForAnotherQuoteIsRefused() {
        BookingModel other = bookingService.create(SHARD, order());
        QuoteModel secondQuote = new QuoteModel(UUID.randomUUID(), PROVIDER_ID, ROOM_ID, CHECK_IN, CHECK_IN.plusDays(1),
            1, 1, 0, false, 10_000, null, null, 0, 10_000, "USD", EXPIRES_AT);
        when(inventoryExternalApi.findQuote(SHARD, PROVIDER_ID, secondQuote.quoteId())).thenReturn(Optional.of(secondQuote));
        when(bookingRepository.findByPaymentReference(SHARD, PROVIDER_ID, "pi_123")).thenReturn(Optional.of(other));

        assertThatExceptionOfType(PartnerException.class)
            .isThrownBy(() -> bookingService.create(SHARD, new BookingOrder(PROVIDER_ID, secondQuote.quoteId(), "order-2", "pi_123",
                new Money(10_000, "USD"), "guest-1", "Lan Tran", EXPIRES_AT)))
            .satisfies(ex -> assertThat(ex.error().details().getFirst().field()).isEqualTo("paymentReference"));
    }

    @Test
    void anOrderIdAlreadyUsedForAnotherPaymentIsRefused() {
        BookingModel booked = bookingService.create(SHARD, order());
        when(bookingRepository.findByCpOrderId(SHARD, "order-1")).thenReturn(Optional.of(booked));

        assertThat(bookingService.create(SHARD, order())).isEqualTo(booked);
        assertThatExceptionOfType(PartnerException.class)
            .isThrownBy(() -> bookingService.create(SHARD, new BookingOrder(PROVIDER_ID, QUOTE.quoteId(), "order-1", "pi_456",
                new Money(18_000, "USD"), "guest-1", "Lan Tran", EXPIRES_AT)))
            .satisfies(ex -> assertThat(ex.error().details().getFirst().field()).isEqualTo("cpOrderId"));
    }
}
