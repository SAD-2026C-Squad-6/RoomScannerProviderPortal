package shrinejar.roomscanner_catalogueservice.image.dto;

import java.util.List;
import java.util.UUID;

/** Body of the reorder request: every image of the room, in the new order. */
public record ImageOrderForm(List<UUID> imageIds) {}
