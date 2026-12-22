package shrinejar.roomscanner_catalogueservice.image.dto;

import java.util.UUID;

/** A stored image without its bytes. Positions run from 1 (the cover) in the database. */
public record ImageView(
    UUID imageId,
    UUID roomId,
    String contentType,
    int position) {}
