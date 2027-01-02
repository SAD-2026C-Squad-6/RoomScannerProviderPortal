package shrinejar.roomscanner_bookingservice.inventory.dto;

/** version is the one the provider loaded. A field that is null stays as it is. */
public record UpdatePackageRequest(
    Integer version,
    String name,
    Integer value) {}
