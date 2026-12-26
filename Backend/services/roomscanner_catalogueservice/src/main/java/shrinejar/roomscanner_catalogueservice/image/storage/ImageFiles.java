package shrinejar.roomscanner_catalogueservice.image.storage;

/** One image, ready to store in its two sizes. */
public record ImageFiles(
    String contentType,
    byte[] thumbnail,
    byte[] full) {}
