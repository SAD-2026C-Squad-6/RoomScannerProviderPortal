package shrinejar.roomscanner_catalogueservice.branch.dto;

/**
 * Body of create (C1) and edit (C2) branch requests.
 * version: required on edit, the version the client last read (R7, two tabs); ignored on create.
 */
public record BranchForm(
    String name,
    String address,
    String cityId,
    Integer version) {}
