package shrinejar.roomscanner_bookingservice.payout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;

import shrinejar.roomscanner_bookingservice.payout.model.DuePayout;
import shrinejar.roomscanner_bookingservice.payout.model.TransferResult;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionLog;

@ExtendWith(MockitoExtension.class)
class PayoutSenderTest {

    private static final short SHARD_0 = 0;
    private static final short SHARD_1 = 1;
    private static final Instant NOW = Instant.parse("2027-01-10T14:00:00Z");

    @Mock
    private PayoutRepository payoutRepository;

    @Mock
    private PayoutService payoutService;

    @Mock
    private StripeClient stripeClient;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private AttentionLog attentionLog;

    private PayoutSender sender;

    @BeforeEach
    void setUp() {
        sender = new PayoutSender(payoutRepository, payoutService, stripeClient,
            Map.of(SHARD_0, transactionManager, SHARD_1, transactionManager), attentionLog, Clock.fixed(NOW, ZoneOffset.UTC));
        when(payoutRepository.getShardIds()).thenReturn(Set.of(SHARD_0, SHARD_1));
    }

    private static DuePayout payout(String cpOrderId) {
        return new DuePayout(UUID.randomUUID(), UUID.randomUUID(), BookingStatus.CANCELLED, cpOrderId, "guest-1", "pi_1", 20_010, "USD", 0);
    }

    @Test
    void stripeIsAskedBeforeTheTransactionThatSavesItsAnswer() {
        DuePayout payout = payout("order-1");
        when(payoutRepository.takeDue(SHARD_0, NOW)).thenReturn(Optional.of(payout), Optional.empty());
        when(payoutRepository.takeDue(SHARD_1, NOW)).thenReturn(Optional.empty());
        when(stripeClient.sendBack(payout)).thenReturn(TransferResult.sent("tr_1"));
        when(payoutService.settle(SHARD_0, payout.bookingId(), TransferResult.sent("tr_1"))).thenReturn(true);

        sender.sendDue();

        InOrder steps = inOrder(stripeClient, transactionManager, payoutService);
        steps.verify(stripeClient).sendBack(payout);
        steps.verify(transactionManager).getTransaction(any());
        steps.verify(payoutService).settle(SHARD_0, payout.bookingId(), TransferResult.sent("tr_1"));
        steps.verify(transactionManager).commit(any());
        verifyNoInteractions(attentionLog);
    }

    @Test
    void whenStripeRefusesAPersonIsTold() {
        DuePayout payout = payout("order-1");
        TransferResult refused = TransferResult.refused("account_invalid");
        when(payoutRepository.takeDue(SHARD_0, NOW)).thenReturn(Optional.of(payout), Optional.empty());
        when(payoutRepository.takeDue(SHARD_1, NOW)).thenReturn(Optional.empty());
        when(stripeClient.sendBack(payout)).thenReturn(refused);
        when(payoutService.settle(SHARD_0, payout.bookingId(), refused)).thenReturn(true);

        sender.sendDue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, ?>> details = ArgumentCaptor.forClass(Map.class);
        verify(attentionLog).raise(eq(AttentionCode.RETURN_FAILED), details.capture());
        assertThat(details.getValue().get("cpOrderId")).isEqualTo("order-1");
        assertThat(details.getValue().get("error")).isEqualTo("payout_failed: account_invalid");
    }

    @Test
    void withoutAClearAnswerNothingIsSavedOrTold() {
        DuePayout payout = payout("order-1");
        when(payoutRepository.takeDue(SHARD_0, NOW)).thenReturn(Optional.of(payout), Optional.empty());
        when(payoutRepository.takeDue(SHARD_1, NOW)).thenReturn(Optional.empty());
        when(stripeClient.sendBack(payout)).thenReturn(TransferResult.notKnown());

        sender.sendDue();

        verify(payoutService, never()).settle(anyShort(), any(), any());
        verifyNoInteractions(transactionManager, attentionLog);
    }

    @Test
    void aRefusalSomebodyElseAlreadySavedIsToldOnce() {
        DuePayout payout = payout("order-1");
        when(payoutRepository.takeDue(SHARD_0, NOW)).thenReturn(Optional.of(payout), Optional.empty());
        when(payoutRepository.takeDue(SHARD_1, NOW)).thenReturn(Optional.empty());
        when(stripeClient.sendBack(payout)).thenReturn(TransferResult.refused("account_invalid"));
        when(payoutService.settle(anyShort(), any(), any())).thenReturn(false);

        sender.sendDue();

        verifyNoInteractions(attentionLog);
    }

    @Test
    void aShardThatIsDownDoesNotStopTheOther() {
        DuePayout first = payout("order-1");
        DuePayout second = payout("order-2");
        when(payoutRepository.takeDue(SHARD_0, NOW)).thenThrow(new DataAccessResourceFailureException("down"));
        when(payoutRepository.takeDue(SHARD_1, NOW)).thenReturn(Optional.of(first), Optional.of(second), Optional.empty());
        when(stripeClient.sendBack(any())).thenReturn(TransferResult.notKnown());

        sender.sendDue();

        verify(stripeClient).sendBack(first);
        verify(stripeClient).sendBack(second);
    }
}
