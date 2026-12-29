package shrinejar.roomscanner_bookingservice.inventory.dto;

import java.util.UUID;

/** The package to put on a room; null takes the current one off. */
public record AssignPackageRequest(UUID packageId) {}
