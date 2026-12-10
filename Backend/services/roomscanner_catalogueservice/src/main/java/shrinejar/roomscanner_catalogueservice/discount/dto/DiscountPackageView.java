package shrinejar.roomscanner_catalogueservice.discount.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** What the provider frontend gets back for a discount package. */
public record DiscountPackageView(
    UUID packageId,
    String name,
    String type,
    BigDecimal value,
    String currency,
    int version,
    String status,
    OffsetDateTime effectiveUntil,
    OffsetDateTime createdAt) {}
