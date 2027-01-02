package shrinejar.roomscanner_bookingservice.inventory;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_bookingservice.inventory.dto.AssignPackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.CreatePackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.DiscountPackageResponse;
import shrinejar.roomscanner_bookingservice.inventory.dto.RoomPolicyResponse;
import shrinejar.roomscanner_bookingservice.inventory.dto.UpdatePackageRequest;
import shrinejar.roomscanner_bookingservice.shared.dto.Page;

@RestController
@RequestMapping("/api/v1")
class DiscountController {

    // Set by the API Gateway from the access token. A client's own value never gets through
    private static final String PROVIDER_ID_HEADER = "X-Provider-Id";

    private final DiscountInternalApi discountInternalApi;

    DiscountController(DiscountInternalApi discountInternalApi) {
        this.discountInternalApi = discountInternalApi;
    }

    @GetMapping("/discounts")
    Page<DiscountPackageResponse> list(@RequestHeader(PROVIDER_ID_HEADER) UUID providerId) {
        return discountInternalApi.list(providerId);
    }

    @PostMapping("/discounts")
    @ResponseStatus(HttpStatus.CREATED)
    DiscountPackageResponse create(@RequestHeader(PROVIDER_ID_HEADER) UUID providerId, @RequestBody CreatePackageRequest request) {
        return discountInternalApi.create(providerId, request);
    }

    @PatchMapping("/discounts/{packageId}")
    DiscountPackageResponse update(
        @RequestHeader(PROVIDER_ID_HEADER) UUID providerId,
        @PathVariable UUID packageId,
        @RequestBody UpdatePackageRequest request) {
        return discountInternalApi.update(providerId, packageId, request);
    }

    @PostMapping("/discounts/{packageId}/cancel")
    DiscountPackageResponse cancel(@RequestHeader(PROVIDER_ID_HEADER) UUID providerId, @PathVariable UUID packageId) {
        return discountInternalApi.cancel(providerId, packageId);
    }

    @GetMapping("/discounts/rooms")
    Page<RoomPolicyResponse> listRooms(@RequestHeader(PROVIDER_ID_HEADER) UUID providerId) {
        return discountInternalApi.listRooms(providerId);
    }

    @PutMapping("/rooms/{roomId}/discount")
    RoomPolicyResponse assign(
        @RequestHeader(PROVIDER_ID_HEADER) UUID providerId,
        @PathVariable UUID roomId,
        @RequestBody AssignPackageRequest request) {
        return discountInternalApi.assign(providerId, roomId, request);
    }
}
