package shrinejar.roomscanner_accountservice.account.dto;

import java.time.Instant;

import shrinejar.roomscanner_accountservice.shared.enums.PmsStatus;

/** The PMS subscription as the provider sees it. Both dates are null until the first payment. */
public record PmsSubscriptionResponse(
    PmsStatus status,
    Instant periodStart,
    Instant periodEnd,
    Price price) {

    /** @param amount in cents */
    public record Price(int amount, String currency) {}
}
