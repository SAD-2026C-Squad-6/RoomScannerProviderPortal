package shrinejar.roomscanner_bookingservice.inventory;

import java.util.UUID;

import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_bookingservice.inventory.dto.QuantityRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.SellableResponse;

@RestController
@RequestMapping("/api/v1/rooms/{roomId}")
class InventoryController {

    // Set by the API Gateway from the access token. A client's own value never gets through
    private static final String PROVIDER_ID_HEADER = "X-Provider-Id";

    private final InventoryInternalApi inventoryInternalApi;

    InventoryController(InventoryInternalApi inventoryInternalApi) {
        this.inventoryInternalApi = inventoryInternalApi;
    }

    @PatchMapping("/sellable")
    SellableResponse changeQuantity(
        @RequestHeader(PROVIDER_ID_HEADER) UUID providerId,
        @PathVariable UUID roomId,
        @RequestBody QuantityRequest request) {
        return inventoryInternalApi.changeQuantity(providerId, roomId, request);
    }
}
