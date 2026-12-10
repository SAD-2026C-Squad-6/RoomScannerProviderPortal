package shrinejar.roomscanner_catalogueservice.discount.dto;

import java.util.Map;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

public record DiscountResult(
    DiscountResultStatus status,
    DiscountPackageView discountPackage,
    Map<String, FieldError> errors) {

    public static DiscountResult success(DiscountPackageView discountPackage) {
        return new DiscountResult(DiscountResultStatus.SUCCESS, discountPackage, Map.of());
    }

    public static DiscountResult invalid(Map<String, FieldError> errors) {
        return new DiscountResult(DiscountResultStatus.INVALID_FORM, null, errors);
    }

    public static DiscountResult notFound() {
        return new DiscountResult(DiscountResultStatus.NOT_FOUND, null, Map.of());
    }
}
