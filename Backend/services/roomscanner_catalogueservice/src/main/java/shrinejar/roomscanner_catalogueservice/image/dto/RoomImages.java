package shrinejar.roomscanner_catalogueservice.image.dto;

import java.util.List;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;

/** A room's images in display order, with the room's version. An archived room has no version. */
public record RoomImages(
    UUID roomId,
    List<ImageSummary> images,
    Integer version) {}
