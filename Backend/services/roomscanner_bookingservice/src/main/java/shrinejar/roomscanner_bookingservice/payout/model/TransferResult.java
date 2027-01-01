package shrinejar.roomscanner_bookingservice.payout.model;

import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;

/**
 * What Stripe said about one try to send a guest's money back.
 *
 * @param status PENDING when Stripe gave no clear answer, so the money may or may not have been sent
 * @param payoutRef Stripe's transfer (tr_...), null unless it was sent
 * @param failureReason in the words of the contract with the Customer Portal, null unless Stripe refused it
 */
public record TransferResult(PayoutStatus status, String payoutRef, String failureReason) {

    public static TransferResult sent(String payoutRef) {
        return new TransferResult(PayoutStatus.SUCCEEDED, payoutRef, null);
    }

    public static TransferResult refused(String code) {
        return new TransferResult(PayoutStatus.FAILED, null, "payout_failed: " + code);
    }

    public static TransferResult notKnown() {
        return new TransferResult(PayoutStatus.PENDING, null, null);
    }
}
