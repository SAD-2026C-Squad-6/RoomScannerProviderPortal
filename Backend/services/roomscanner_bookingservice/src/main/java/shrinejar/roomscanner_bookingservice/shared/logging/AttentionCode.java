package shrinejar.roomscanner_bookingservice.shared.logging;

/** The problems that need a person. */
public enum AttentionCode {

    /** A received message kept failing and went to the dead-letter topic: fix the cause, then send it again. */
    DLQ_MESSAGE
}
