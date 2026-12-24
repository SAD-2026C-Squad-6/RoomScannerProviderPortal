package shrinejar.roomscanner_catalogueservice.shared.logging;

/**
 * The problems that need a person (guide, "Logging and alerts"). Each one is written once per occurrence by
 * {@link AttentionLog}; the comment says what a person does about it.
 */
public enum AttentionCode {

    /** A room is still ARCHIVE_PENDING after 3 re-requests (B5): check Booking and payment answers room.closed. */
    ARCHIVE_STUCK,

    /** A favourited-event request still has no ratings after 3 retries (B5): check CP's rating replies. */
    EVENT_RETRY_EXHAUSTED,

    /** A consumed message keeps failing and went to the dead-letter topic: fix the cause, then replay it (S6). */
    DLQ_MESSAGE,

    /** An ACTIVE room has no avail:v1 or price:v1 key in the read model: ask Booking and payment to rebuild it. */
    READ_MODEL_KEY_MISSING
}
