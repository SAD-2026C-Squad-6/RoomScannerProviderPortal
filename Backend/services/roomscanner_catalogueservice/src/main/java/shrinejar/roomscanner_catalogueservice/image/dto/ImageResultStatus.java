package shrinejar.roomscanner_catalogueservice.image.dto;

/** Outcomes of image operations; the controller maps each to the guide's error code. */
public enum ImageResultStatus {
    SUCCESS,
    NO_FILE,            // the upload has no file, or an empty one
    INVALID,            // a wrong reorder list, or no version
    NOT_FOUND,          // NOT_FOUND, including another provider's room
    STATE_CONFLICT,     // the room is not ACTIVE, or was changed since the client read it
    LIMIT_REACHED,      // already 10 images
    FILE_TOO_LARGE,     // over 5 MB
    UNSUPPORTED_FILE,   // not a JPEG or PNG picture by its content
    STORAGE_UNAVAILABLE // the image provider did not take the file; nothing was saved
}
