package shrinejar.roomscanner_catalogueservice.discount;

import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.DiscountPackageSummary;

/** Discount packages for other modules (the room module assigns them and copies them into events). */
public interface DiscountExternalApi {

    Optional<DiscountPackageSummary> findPackage(UUID packageId);
}
