package shrinejar.roomscanner_bookingservice.shared.dto;

import shrinejar.roomscanner_bookingservice.shared.enums.PayoutStatus;

/**
 * A customer's money on its way back, as the contract with the Customer Portal has it.
 *
 * @param payoutRef Stripe's transfer, null until there is one
 * @param failureReason null unless Stripe refused it
 */
public record ReturnPayout(String payoutRef, PayoutStatus status, Money amount, String failureReason) {}
