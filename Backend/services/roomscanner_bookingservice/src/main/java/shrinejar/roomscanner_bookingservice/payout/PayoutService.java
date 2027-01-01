package shrinejar.roomscanner_bookingservice.payout;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.PayoutOutcome;
import shrinejar.roomscanner_bookingservice.payout.model.PaidOrder;
import shrinejar.roomscanner_bookingservice.payout.model.TransferResult;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.dto.ReturnPayout;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;

@Service
class PayoutService implements PayoutExternalApi {

    private final PayoutRepository payoutRepository;
    private final OutcomeExternalApi outcomeExternalApi;
    private final Clock clock;

    PayoutService(PayoutRepository payoutRepository, OutcomeExternalApi outcomeExternalApi, Clock clock) {
        this.payoutRepository = payoutRepository;
        this.outcomeExternalApi = outcomeExternalApi;
        this.clock = clock;
    }

    @Override
    public void giveBack(short shardId, UUID bookingId) {
        payoutRepository.insert(shardId, bookingId, clock.instant());
    }

    @Override
    public void giveBackAndTell(short shardId, UUID bookingId) {
        if (payoutRepository.insert(shardId, bookingId, clock.instant())) {
            tell(shardId, bookingId, PayoutStatus.PENDING, null, null);
        }
    }

    /**
     * Saves what Stripe answered and tells the Customer Portal. Call it inside a transaction on the shard.
     *
     * @param result sent or refused, not PENDING
     * @return false when the return was already settled. Then nothing is changed
     */
    boolean settle(short shardId, UUID bookingId, TransferResult result) {
        if (!payoutRepository.settle(shardId, bookingId, result.status(), result.payoutRef(), result.failureReason())) {
            return false;
        }
        tell(shardId, bookingId, result.status(), result.payoutRef(), result.failureReason());
        return true;
    }

    private void tell(short shardId, UUID bookingId, PayoutStatus status, String payoutRef, String failureReason) {
        PaidOrder order = payoutRepository.takeNextVersion(shardId, bookingId);
        outcomeExternalApi.record(shardId, new PayoutOutcome(order.providerId(),
            order.status() == BookingStatus.REJECTED ? null : bookingId,   // CP never got a reference for it
            order.cpOrderId(), order.outcomeVersion(), order.paymentReference(),
            new ReturnPayout(payoutRef, status, new Money(order.paidAmount(), order.paidCurrency()), failureReason),
            OffsetDateTime.now(clock)));
    }
}
