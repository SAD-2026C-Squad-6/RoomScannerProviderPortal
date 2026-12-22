package shrinejar.roomscanner_catalogueservice.shared.web;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/** The Idempotency-Key cannot be used for this request; nothing was created. */
public class IdempotencyKeyException extends RuntimeException {

    private final ErrorCode code;
    private final FieldError error;

    private IdempotencyKeyException(ErrorCode code, String detail, FieldError error) {
        super(detail);
        this.code = code;
        this.error = error;
    }

    public static IdempotencyKeyException invalid(int maxLength) {
        return new IdempotencyKeyException(ErrorCode.MALFORMED_REQUEST, "The Idempotency-Key header is invalid.",
            new FieldError("INVALID", "Send 1 to " + maxLength + " characters, or leave the header out"));
    }

    public static IdempotencyKeyException reused() {
        return new IdempotencyKeyException(ErrorCode.VERSION_CONFLICT, "This Idempotency-Key was already used for a different request.",
            new FieldError("REUSED", "Use a new key for every new create"));
    }

    public ErrorCode code() {
        return code;
    }

    public FieldError error() {
        return error;
    }
}
