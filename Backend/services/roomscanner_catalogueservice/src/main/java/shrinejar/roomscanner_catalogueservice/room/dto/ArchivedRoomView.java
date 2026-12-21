package shrinejar.roomscanner_catalogueservice.room.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** An archived room, read-only. Its images are left out until the team decides whether to show them. */
public record ArchivedRoomView(
    UUID roomId,
    UUID branchId,
    String name,
    String roomType,
    int capacity,
    List<String> amenities,
    OffsetDateTime archivedAt) {}
