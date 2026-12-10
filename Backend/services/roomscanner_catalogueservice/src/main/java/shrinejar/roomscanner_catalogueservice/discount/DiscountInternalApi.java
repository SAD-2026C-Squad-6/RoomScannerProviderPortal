package shrinejar.roomscanner_catalogueservice.discount;

import java.util.List;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageForm;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageView;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountResult;

/** Discount package operations for this module's controller only. */
interface DiscountInternalApi {

    DiscountResult createPackage(UUID providerId, DiscountPackageForm form);

    List<DiscountPackageView> listPackages(UUID providerId);

    DiscountResult getPackage(UUID providerId, UUID packageId);

    /** Cancels the program and removes it from every room. Cancelling twice changes nothing. */
    DiscountResult cancelPackage(UUID providerId, UUID packageId);
}
