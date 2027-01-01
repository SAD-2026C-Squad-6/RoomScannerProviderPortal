package shrinejar.roomscanner_bookingservice.payout;

import java.time.Clock;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.payout.model.DuePayout;
import shrinejar.roomscanner_bookingservice.payout.model.TransferResult;
import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_bookingservice.shared.logging.AttentionLog;

/**
 * Sends the guests' money back and tells the Customer Portal how it went. Without a clear answer from Stripe the return
 * stays as it is and is asked for again. That is also what happens when this service stops halfway.
 */
@Component
@ConditionalOnProperty("app.payout.sender-enabled")
class PayoutSender {

    private static final Logger log = LoggerFactory.getLogger(PayoutSender.class);

    private final PayoutRepository payoutRepository;
    private final PayoutService payoutService;
    private final StripeClient stripeClient;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;
    private final AttentionLog attentionLog;
    private final Clock clock;

    PayoutSender(
        PayoutRepository payoutRepository,
        PayoutService payoutService,
        StripeClient stripeClient,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers,
        AttentionLog attentionLog,
        Clock clock
    ) {
        this.payoutRepository = payoutRepository;
        this.payoutService = payoutService;
        this.stripeClient = stripeClient;
        this.shardTransactionManagers = shardTransactionManagers;
        this.attentionLog = attentionLog;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.payout.check-delay-ms}")
    void sendDue() {
        Set<Short> shardsWithMore = new HashSet<>(payoutRepository.getShardIds());
        // One from each shard in turn, so many returns on one do not hold up the other's
        while (!shardsWithMore.isEmpty()) {
            shardsWithMore.removeIf(shardId -> !sendNext(shardId));
        }
    }

    /** Returns false when the shard has nothing to send now. */
    private boolean sendNext(short shardId) {
        try {
            Optional<DuePayout> due = payoutRepository.takeDue(shardId, clock.instant());
            due.ifPresent(payout -> send(shardId, payout));
            return due.isPresent();
        } catch (DataAccessException | TransactionException ex) {
            // One shard being down does not stop the other
            log.warn("Could not send the returns of shard {}, will try again: {}", shardId, ex.toString());
            return false;
        }
    }

    private void send(short shardId, DuePayout payout) {
        // Outside a transaction, as Stripe can take seconds to answer
        TransferResult result = stripeClient.sendBack(payout);
        if (result.status() == PayoutStatus.PENDING) {
            return;
        }

        boolean settled = Boolean.TRUE.equals(new TransactionTemplate(shardTransactionManagers.get(shardId))
            .execute(status -> payoutService.settle(shardId, payout.bookingId(), result)));
        if (!settled) {
            return;
        }
        log.info("Return for order {}: {}", payout.cpOrderId(), result.status());
        if (result.status() == PayoutStatus.FAILED) {
            attentionLog.raise(AttentionCode.RETURN_FAILED, Map.of(
                "bookingId", payout.bookingId(), "cpOrderId", payout.cpOrderId(), "error", result.failureReason()));
        }
    }
}
