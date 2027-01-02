package shrinejar.roomscanner_bookingservice.outcome.model;

/** A saved message that CP has not confirmed yet. */
public record OutcomeMessage(
    String outcomeId,
    String topic,
    String cpOrderId,
    String message,
    int timesSent) {}
