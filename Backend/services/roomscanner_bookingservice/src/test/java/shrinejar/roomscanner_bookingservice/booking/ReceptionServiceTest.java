package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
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
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingDetail;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingFilter;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingSummary;
import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;
import shrinejar.roomscanner_bookingservice.booking.model.ReceivedBookingModel;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.shared.FieldErrorsException;
import shrinejar.roomscanner_bookingservice.shared.RefusalException;
import shrinejar.roomscanner_bookingservice.shared.dto.FieldError;
import shrinejar.roomscanner_bookingservice.shared.dto.Page;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;

@ExtendWith(MockitoExtension.class)
class ReceptionServiceTest {

    private static final short SHARD = 0;
    private static final UUID PROVIDER_ID = UUID.fromString("9daf4ec4-f022-5c60-857c-7075316d9512");   // on shard 0
    private static final UUID BOOKING_ID = UUID.randomUUID();
    private static final ShardedId BOOKING_REF = ShardedId.of(PROVIDER_ID, BOOKING_ID);
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2027-01-10T14:00:00Z");

    @Mock
    private ReceptionRepository receptionRepository;

    @Mock
    private CancellationService cancellationService;

    @Mock
    private OutcomeExternalApi outcomeExternalApi;

    @Mock
    private PlatformTransactionManager transactionManager;

    private ReceptionService receptionService;

    @BeforeEach
    void setUp() {
        receptionService = new ReceptionService(receptionRepository, cancellationService, outcomeExternalApi,
            Map.of(SHARD, transactionManager), Clock.fixed(NOW.toInstant(), ZoneOffset.UTC));
    }

    private static ReceivedBookingModel booking(StayStatus status, OffsetDateTime archivedAt) {
        return new ReceivedBookingModel(BOOKING_ID, PROVIDER_ID, UUID.randomUUID(), UUID.randomUUID(), LocalDate.of(2027, 2, 1),
            LocalDate.of(2027, 2, 3), 1, 2, 0, false, 10_000, null, null, 0, 20_000, "USD", "Lan Tran", "order-1", "pi_123",
            status, NOW.minusDays(1), null, archivedAt, null, null, null, null);
    }

    private void saved(ReceivedBookingModel booking) {
        when(receptionRepository.find(SHARD, PROVIDER_ID, NOW, BOOKING_ID)).thenReturn(Optional.of(booking));
    }

    @Test
    void aWaitingBookingIsLockedReadConfirmedAndToldToCp() {
        saved(booking(StayStatus.PENDING_APPROVAL, null));
        when(receptionRepository.confirm(SHARD, BOOKING_ID, NOW)).thenReturn(2);

        receptionService.approve(PROVIDER_ID, BOOKING_REF);

        InOrder steps = inOrder(receptionRepository, outcomeExternalApi, transactionManager);
        steps.verify(receptionRepository).lock(SHARD, PROVIDER_ID, BOOKING_ID);
        steps.verify(receptionRepository).find(SHARD, PROVIDER_ID, NOW, BOOKING_ID);
        steps.verify(receptionRepository).confirm(SHARD, BOOKING_ID, NOW);
        steps.verify(outcomeExternalApi).record(SHARD, new BookingOutcome(
            PROVIDER_ID, BOOKING_ID, "order-1", 2, BookingStatus.CONFIRMED, null, null, "pi_123", NOW));
        steps.verify(transactionManager).commit(any());
    }

    @ParameterizedTest
    @EnumSource(value = StayStatus.class, names = "PENDING_APPROVAL", mode = EnumSource.Mode.EXCLUDE)
    void anAnsweredBookingCannotBeApproved(StayStatus status) {
        saved(booking(status, null));

        assertThatExceptionOfType(RefusalException.class).isThrownBy(() -> receptionService.approve(PROVIDER_ID, BOOKING_REF))
            .satisfies(refusal -> {
                assertThat(refusal.getStatus().value()).isEqualTo(409);
                assertThat(refusal.getCode()).isEqualTo("BOOKING_STATE_CHANGED");
                assertThat(refusal.getCurrent()).isInstanceOfSatisfying(BookingDetail.class,
                    current -> assertThat(current.summary().status()).isEqualTo(status));
            });
        verify(receptionRepository, never()).confirm(anyShort(), any(), any());
        verifyNoInteractions(outcomeExternalApi);
        verify(transactionManager).rollback(any());
    }

    @Test
    void aBookingIsCancelledWithTheReasonAndShownAsItIsAfterwards() {
        when(receptionRepository.find(SHARD, PROVIDER_ID, NOW, BOOKING_ID))
            .thenReturn(Optional.of(booking(StayStatus.CONFIRMED, null)), Optional.of(booking(StayStatus.CANCELLED, null)));
        when(cancellationService.cancelForProvider(SHARD, BOOKING_ID, "Closed for repairs.")).thenReturn(true);

        BookingDetail answer = receptionService.cancel(PROVIDER_ID, BOOKING_REF, "  Closed for repairs.\n");

        assertThat(answer.summary().status()).isEqualTo(StayStatus.CANCELLED);
        verify(transactionManager).commit(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void aBlankReasonIsNoReason(String reason) {
        saved(booking(StayStatus.PENDING_APPROVAL, null));
        when(cancellationService.cancelForProvider(SHARD, BOOKING_ID, null)).thenReturn(true);

        receptionService.cancel(PROVIDER_ID, BOOKING_REF, reason);

        verify(cancellationService).cancelForProvider(SHARD, BOOKING_ID, null);
    }

    @Test
    void aBookingThatCannotBeCancelledAnyMoreIsShownAsItIs() {
        saved(booking(StayStatus.COMPLETED, null));
        when(cancellationService.cancelForProvider(SHARD, BOOKING_ID, null)).thenReturn(false);

        assertThatExceptionOfType(RefusalException.class).isThrownBy(() -> receptionService.cancel(PROVIDER_ID, BOOKING_REF, null))
            .satisfies(refusal -> {
                assertThat(refusal.getCode()).isEqualTo("BOOKING_STATE_CHANGED");
                assertThat(refusal.getCurrent()).isInstanceOfSatisfying(BookingDetail.class,
                    current -> assertThat(current.summary().status()).isEqualTo(StayStatus.COMPLETED));
            });
        verify(transactionManager).rollback(any());
    }

    @Test
    void anotherProvidersBookingIsNotCancelled() {
        when(receptionRepository.find(SHARD, PROVIDER_ID, NOW, BOOKING_ID)).thenReturn(Optional.empty());

        assertThatExceptionOfType(RefusalException.class).isThrownBy(() -> receptionService.cancel(PROVIDER_ID, BOOKING_REF, null))
            .satisfies(refusal -> assertThat(refusal.getStatus().value()).isEqualTo(404));
        verifyNoInteractions(cancellationService);
    }

    @Test
    void aReasonHasAtMost500Characters() {
        saved(booking(StayStatus.CONFIRMED, null));
        String longest = "a".repeat(500);
        when(cancellationService.cancelForProvider(SHARD, BOOKING_ID, longest)).thenReturn(true);

        receptionService.cancel(PROVIDER_ID, BOOKING_REF, longest);
        assertThatExceptionOfType(FieldErrorsException.class)
            .isThrownBy(() -> receptionService.cancel(PROVIDER_ID, BOOKING_REF, longest + "a"))
            .satisfies(refusal -> assertThat(refusal.getErrors()).extracting(FieldError::field).containsExactly("reason"));
    }

    @ParameterizedTest
    @CsvSource({"COMPLETED, true", "CANCELLED, true", "CONFIRMED, false", "PENDING_APPROVAL, false"})
    void onlyCompletedAndCancelledBookingsAreArchived(StayStatus status, boolean allowed) {
        saved(booking(status, null));

        if (allowed) {
            receptionService.archive(PROVIDER_ID, BOOKING_REF);
            verify(receptionRepository).setArchivedAt(SHARD, BOOKING_ID, NOW);
        } else {
            assertThatExceptionOfType(RefusalException.class).isThrownBy(() -> receptionService.archive(PROVIDER_ID, BOOKING_REF));
            verify(receptionRepository, never()).setArchivedAt(anyShort(), any(), any());
        }
    }

    @Test
    void archivingAgainKeepsTheFirstTime() {
        saved(booking(StayStatus.CANCELLED, NOW.minusDays(3)));

        assertThat(receptionService.archive(PROVIDER_ID, BOOKING_REF).summary().archivedAt()).isEqualTo(NOW.minusDays(3));
        verify(receptionRepository, never()).setArchivedAt(anyShort(), any(), any());
    }

    @Test
    void aFullPageOnlyHasANextPageWhenAnotherBookingFollows() {
        BookingFilter filter = new BookingFilter(StayStatus.CONFIRMED, false, null, null, null, null, null);
        when(receptionRepository.list(eq(SHARD), eq(PROVIDER_ID), eq(NOW), eq(filter), eq(BookingSort.SOONEST_STAY_FIRST), any(), anyInt()))
            .thenReturn(Collections.nCopies(20, booking(StayStatus.CONFIRMED, null)))
            .thenReturn(Collections.nCopies(21, booking(StayStatus.CONFIRMED, null)));

        Page<BookingSummary> last = receptionService.list(PROVIDER_ID, filter, null, null);
        Page<BookingSummary> first = receptionService.list(PROVIDER_ID, filter, null, null);

        assertThat(last.items()).hasSize(20);
        assertThat(last.nextCursor()).isNull();
        assertThat(first.items()).hasSize(20);
        assertThat(first.nextCursor()).isNotNull();
    }

    @Test
    void aSearchTextThatIsTooLongIsRefused() {
        BookingFilter filter = new BookingFilter(null, false, null, null, "a".repeat(101), null, null);

        assertThatExceptionOfType(FieldErrorsException.class).isThrownBy(() -> receptionService.list(PROVIDER_ID, filter, null, null));
        verifyNoInteractions(receptionRepository);
    }
}
