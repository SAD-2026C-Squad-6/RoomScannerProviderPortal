package shrinejar.roomscanner_catalogueservice.shared.dto;

import java.util.UUID;

/** Where a branch is: the room module copies the city and its time zone into room.created for Booking. */
public record BranchLocation(
    UUID branchId,
    String cityId,
    String timeZone) {}
