package shrinejar.roomscanner_bookingservice.shared.logging;

/** The problems that need a person. */
public enum AttentionCode {

    /** A received message kept failing and went to the dead-letter topic: fix the cause, then send it again. */
    DLQ_MESSAGE,

    /** CP refused a booking outcome or never confirmed it, so its guest may not know: settle it with CP's team. */
    OUTCOME_NOT_CONFIRMED,
    /** Stripe refused to send a guest's money back, and nothing asks again by itself: fix the cause, then send it. */
    RETURN_FAILED
}
