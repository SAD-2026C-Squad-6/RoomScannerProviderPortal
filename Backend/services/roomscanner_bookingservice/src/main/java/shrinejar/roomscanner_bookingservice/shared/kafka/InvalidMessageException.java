package shrinejar.roomscanner_bookingservice.shared.kafka;

/** A received message that can never be handled, however often it is retried: broken JSON or a wrong field. */
public class InvalidMessageException extends RuntimeException {

    public InvalidMessageException(String message) {
        super(message);
    }

    public InvalidMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
