package shrinejar.roomscanner_catalogueservice.image.dto;

/** Outcomes of image operations; the controller maps each to the guide's error code. */
public enum ImageResultStatus {
    SUCCESS,
    INVALID,            // VALIDATION_FAILED, e.g. no file or a wrong reorder list
    NOT_FOUND,          // NOT_FOUND, including another provider's room
    STATE_CONFLICT,     // the room is not ACTIVE
    LIMIT_REACHED,      // already 10 images
    FILE_TOO_LARGE,     // over 5 MB
    UNSUPPORTED_FILE    // not JPEG or PNG by its content
}
