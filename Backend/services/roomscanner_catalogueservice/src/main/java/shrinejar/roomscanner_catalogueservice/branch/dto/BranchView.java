package shrinejar.roomscanner_catalogueservice.branch.dto;

import java.util.UUID;

/** What the frontend gets back for a branch (C8 lists branches with their city and active room count). */
public record BranchView(
    UUID branchId,
    String name,
    String address,
    String cityId,
    String cityName,
    String countryCode,
    int version,
    int activeRoomCount) {

    public BranchView withActiveRoomCount(int count) {
        return new BranchView(branchId, name, address, cityId, cityName, countryCode, version, count);
    }
}
