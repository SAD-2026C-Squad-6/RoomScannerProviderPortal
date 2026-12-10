package shrinejar.roomscanner_catalogueservice.shared.dto;

import java.util.UUID;

/** A room image as shown inside room details and search results. url serves the bytes (CAT-13). */
public record ImageSummary(
    UUID imageId,
    String url,
    int position) {}
