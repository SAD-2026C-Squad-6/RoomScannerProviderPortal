package shrinejar.roomscanner_catalogueservice.shared.event;

import java.util.UUID;

/**
 * In-process event (not Kafka): a provider cancelled a discount program. Published inside the
 * cancel transaction; the room module removes the package from its rooms and records their
 * room-changed events in that same transaction.
 */
public record DiscountPackageCancelled(UUID packageId, UUID providerId) {}
