package shrinejar.roomscanner_catalogueservice.shared.kafka;

/**
 * A received message that can never be handled, however often it is retried: broken JSON or a wrong field.
 * The listener error handler sends it straight to the dead-letter topic instead of retrying it.
 */
public class InvalidMessageException extends RuntimeException {

    public InvalidMessageException(String message) {
        super(message);
    }

    public InvalidMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
