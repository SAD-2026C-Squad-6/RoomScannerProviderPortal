package shrinejar.roomscanner_catalogueservice.discount.dto;

import java.math.BigDecimal;

/**
 * Body of the create-package request (CAT-8).
 * type PERCENT: value 0 < v <= 100, no currency. type FIXED: whole amount in minor units, currency required.
 */
public record DiscountPackageForm(
    String name,
    String type,
    BigDecimal value,
    String currency) {}
