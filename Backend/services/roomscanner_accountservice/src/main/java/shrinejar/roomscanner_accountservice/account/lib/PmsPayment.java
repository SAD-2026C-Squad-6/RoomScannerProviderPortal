package shrinejar.roomscanner_accountservice.account.lib;

import java.time.Instant;
import java.util.UUID;

/** A finished PMS payment that Stripe reported. */
public record PmsPayment(
    UUID accountId,
    String checkoutId,
    Instant paidAt) {}
