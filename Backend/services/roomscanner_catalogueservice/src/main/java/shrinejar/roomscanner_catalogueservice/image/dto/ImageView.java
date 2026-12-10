package shrinejar.roomscanner_catalogueservice.image.dto;

import java.util.UUID;

/** Image metadata for the provider frontend. The bytes are fetched from url. */
public record ImageView(
    UUID imageId,
    UUID roomId,
    String url,
    String contentType,
    int position,
    long sizeBytes) {}
