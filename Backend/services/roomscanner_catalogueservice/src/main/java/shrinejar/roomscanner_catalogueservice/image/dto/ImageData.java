package shrinejar.roomscanner_catalogueservice.image.dto;

/** One stored image file, for serving it. */
public record ImageData(
    String contentType,
    byte[] bytes) {}
