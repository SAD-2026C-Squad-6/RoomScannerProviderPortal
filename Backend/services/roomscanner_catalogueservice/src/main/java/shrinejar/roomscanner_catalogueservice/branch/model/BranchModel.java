package shrinejar.roomscanner_catalogueservice.branch.model;

import java.util.UUID;

public record BranchModel(
    UUID branchId,
    UUID providerId,
    String cityId,
    String name,
    String address,
    int version) {}
