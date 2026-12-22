package shrinejar.roomscanner_catalogueservice.shared.dto;

import java.util.UUID;

/** One room image as clients see it. Positions start at 0 here, and 0 is the cover. */
public record ImageSummary(
    UUID imageId,
    String thumbnailUrl,
    String fullUrl,
    String contentType,
    int position) {}
