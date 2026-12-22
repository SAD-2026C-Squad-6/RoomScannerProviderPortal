package shrinejar.roomscanner_catalogueservice.image.dto;

/** The stored bytes of one image, for serving it. */
public record ImageData(
    String contentType,
    byte[] bytes) {}
