package shrinejar.roomscanner_catalogueservice.shared.web;

import org.springframework.http.HttpStatus;

/**
 * Error codes from the development guide ("Errors"). Every error reply carries one in its "code" field;
 * Kafka replies will use the same codes in their status field.
 */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),     // a field is missing, malformed or out of range; lists each field
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),      // no provider identity (the gateway sets X-Provider-Id)
    NOT_FOUND(HttpStatus.NOT_FOUND),               // the id does not exist, or another provider owns it
    STATE_CONFLICT(HttpStatus.CONFLICT),           // not allowed in the current state, or a stale version
    LIMIT_REACHED(HttpStatus.CONFLICT),            // a count limit, such as 10 images per room
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),  // an image over the size limit
    UNSUPPORTED_FILE(HttpStatus.UNSUPPORTED_MEDIA_TYPE), // not JPEG or PNG by its content
    PARTNER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE), // CP or the image provider did not answer
    INTERNAL(HttpStatus.INTERNAL_SERVER_ERROR);    // anything unexpected

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
