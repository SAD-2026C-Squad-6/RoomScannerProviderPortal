package shrinejar.roomscanner_catalogueservice.image.storage;

/** The image provider is unreachable or refused the request. */
public class ImageStorageException extends RuntimeException {

    public ImageStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
