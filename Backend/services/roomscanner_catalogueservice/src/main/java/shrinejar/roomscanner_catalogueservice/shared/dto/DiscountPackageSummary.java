package shrinejar.roomscanner_catalogueservice.shared.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * A discount package as other modules see it (the room module copies it into room-changed events).
 * PERCENT: value is a percentage. FIXED: value is an amount off each night in minor units of currency.
 */
public record DiscountPackageSummary(
    UUID packageId,
    UUID providerId,
    String name,
    String type,
    BigDecimal value,
    String currency,
    int version,
    String status) {

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }
}
