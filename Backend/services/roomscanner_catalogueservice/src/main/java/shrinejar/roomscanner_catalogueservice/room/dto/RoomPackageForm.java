package shrinejar.roomscanner_catalogueservice.room.dto;

import java.util.UUID;

/** Body of the assign-discount request: which of the provider's packages applies to the room. */
public record RoomPackageForm(UUID packageId) {}
