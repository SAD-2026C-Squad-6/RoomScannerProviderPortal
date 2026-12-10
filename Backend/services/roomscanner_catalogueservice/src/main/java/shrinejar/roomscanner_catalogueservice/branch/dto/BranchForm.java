package shrinejar.roomscanner_catalogueservice.branch.dto;

/** Body of create/edit branch requests (CAT-2). */
public record BranchForm(
    String name,
    String address,
    String cityId) {}
