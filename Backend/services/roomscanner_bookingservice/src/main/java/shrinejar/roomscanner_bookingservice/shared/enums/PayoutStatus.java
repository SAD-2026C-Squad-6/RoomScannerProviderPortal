package shrinejar.roomscanner_bookingservice.shared.enums;

/** Where a guest's money is on its way back, with the names the contract with the Customer Portal uses. */
public enum PayoutStatus {
    /** Not sent yet, or Stripe has not answered yet. */
    PENDING,
    SUCCEEDED,
    /** Stripe refused it. The booking stays cancelled. */
    FAILED
}
