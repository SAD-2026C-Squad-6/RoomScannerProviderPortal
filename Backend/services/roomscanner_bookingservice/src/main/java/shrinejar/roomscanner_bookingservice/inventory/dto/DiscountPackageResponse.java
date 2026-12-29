package shrinejar.roomscanner_bookingservice.inventory.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.inventory.model.DiscountPackageModel;

/** roomCount is the rooms on sale that have the package now. currency is always null: only an amount would have one. */
public record DiscountPackageResponse(
    UUID packageId,
    String name,
    String type,
    int value,
    String currency,
    String status,
    String eligibility,
    long roomCount,
    int version,
    OffsetDateTime createdAt,
    OffsetDateTime cancelledAt) {

    public static DiscountPackageResponse of(DiscountPackageModel saved, long roomCount) {
        return new DiscountPackageResponse(saved.packageId(), saved.name(), "PERCENT", saved.percentOff(), null,
            saved.cancelledAt() == null ? "ACTIVE" : "CANCELLED", "PREMIUM", roomCount, saved.version(),
            saved.createdAt(), saved.cancelledAt());
    }
}
