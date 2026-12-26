package shrinejar.roomscanner_catalogueservice.image.dto;

import java.util.UUID;

/** A stored image; storageKey leads to its files. Positions run from 1 (the cover) in the database. */
public record ImageView(
    UUID imageId,
    UUID roomId,
    String storageKey,
    String contentType,
    int position) {}
