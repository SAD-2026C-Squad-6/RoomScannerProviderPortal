package shrinejar.roomscanner_bookingservice.inventory.dto;

/** value is a whole percentage. type is always PERCENT for now. */
public record CreatePackageRequest(
    String name,
    String type,
    Integer value) {}
