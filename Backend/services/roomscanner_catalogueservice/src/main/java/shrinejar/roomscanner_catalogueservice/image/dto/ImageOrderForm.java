package shrinejar.roomscanner_catalogueservice.image.dto;

import java.util.List;
import java.util.UUID;

/** C5 reorder: every image id of the room exactly once, in the new order, with the room version last read. */
public record ImageOrderForm(
    List<UUID> imageIds,
    Integer version) {}
