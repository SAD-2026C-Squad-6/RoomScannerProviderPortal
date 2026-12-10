package shrinejar.roomscanner_catalogueservice.discount;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageForm;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageView;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountResult;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountResultStatus;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.Problems;

/** CAT-8: a provider defines and cancels its Premium discount packages. Assigning one to a room is under /rooms. */
@RestController
@RequestMapping("/discount-packages")
class DiscountController {

    private final DiscountInternalApi discountInternalApi;

    DiscountController(DiscountInternalApi discountInternalApi) {
        this.discountInternalApi = discountInternalApi;
    }

    @PostMapping
    ResponseEntity<?> createPackage(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestBody DiscountPackageForm form) {

        DiscountResult result = discountInternalApi.createPackage(providerId, form);
        if (result.status() == DiscountResultStatus.SUCCESS) {
            return ResponseEntity.created(URI.create("/discount-packages/" + result.discountPackage().packageId()))
                .body(result.discountPackage());
        }
        return toResponse(result);
    }

    @GetMapping
    List<DiscountPackageView> listPackages(@RequestHeader(ProviderIdHeader.NAME) UUID providerId) {
        return discountInternalApi.listPackages(providerId);
    }

    @GetMapping("/{packageId}")
    ResponseEntity<?> getPackage(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID packageId) {

        return toResponse(discountInternalApi.getPackage(providerId, packageId));
    }

    @PostMapping("/{packageId}/cancel")
    ResponseEntity<?> cancelPackage(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID packageId) {

        return toResponse(discountInternalApi.cancelPackage(providerId, packageId));
    }

    private ResponseEntity<?> toResponse(DiscountResult result) {
        return switch (result.status()) {
            case SUCCESS -> ResponseEntity.ok(result.discountPackage());
            case INVALID_FORM -> Problems.of(HttpStatus.BAD_REQUEST, "Some fields are invalid.", result.errors());
            case NOT_FOUND -> Problems.of(HttpStatus.NOT_FOUND, "Discount package not found.", null);
        };
    }
}
