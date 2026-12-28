package shrinejar.roomscanner_bookingservice.inventory.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/** cancelledAt is null while the package is running. */
public record DiscountPackageModel(
    UUID packageId,
    UUID providerId,
    String name,
    int percentOff,
    int version,
    OffsetDateTime createdAt,
    OffsetDateTime cancelledAt) {}
