package shrinejar.roomscanner_catalogueservice.shared.web;

import org.springframework.http.HttpStatus;

/** Every kind of error reply: the contract's "code" and the HTTP status it is sent with. */
public enum ErrorCode {
    MALFORMED_REQUEST("INVALID_REQUEST", HttpStatus.BAD_REQUEST),          // unreadable, or a value of the wrong type
    INVALID_VALUE("INVALID_REQUEST", HttpStatus.UNPROCESSABLE_CONTENT),    // readable, but a field is missing or not allowed
    UNAUTHORIZED("UNAUTHORIZED", HttpStatus.UNAUTHORIZED),                 // no provider identity (the gateway sets X-Provider-Id)
    NOT_FOUND("NOT_FOUND", HttpStatus.NOT_FOUND),                          // the id does not exist, or another provider owns it
    VERSION_CONFLICT("VERSION_CONFLICT", HttpStatus.CONFLICT),             // a stale version, or not allowed in the current state
    IMAGE_LIMIT_REACHED("IMAGE_LIMIT_REACHED", HttpStatus.CONFLICT),       // the room already has 10 images
    PAYLOAD_TOO_LARGE("PAYLOAD_TOO_LARGE", HttpStatus.CONTENT_TOO_LARGE),  // an image over the size limit
    UNSUPPORTED_MEDIA_TYPE("UNSUPPORTED_MEDIA_TYPE", HttpStatus.UNSUPPORTED_MEDIA_TYPE), // not JPEG or PNG by its content
    RATINGS_UNAVAILABLE("RATINGS_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE),          // CP did not give the ratings; try again
    SERVICE_UNAVAILABLE("SERVICE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE),          // the database or image storage is down; try again
    INTERNAL("SERVICE_UNAVAILABLE", HttpStatus.INTERNAL_SERVER_ERROR);     // anything unexpected; the contract has no code for it

    private final String code;
    private final HttpStatus status;

    ErrorCode(String code, HttpStatus status) {
        this.code = code;
        this.status = status;
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }
}
