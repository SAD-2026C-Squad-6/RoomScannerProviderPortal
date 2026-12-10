package shrinejar.roomscanner_catalogueservice.branch.dto;

import java.util.UUID;

/** What the frontend gets back for a branch. */
public record BranchView(
    UUID branchId,
    String name,
    String address,
    String cityId,
    String cityName,
    String countryCode) {}
