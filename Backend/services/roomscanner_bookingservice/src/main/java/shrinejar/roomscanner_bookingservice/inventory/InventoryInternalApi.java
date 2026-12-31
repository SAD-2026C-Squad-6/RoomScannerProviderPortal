package shrinejar.roomscanner_bookingservice.inventory;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.inventory.dto.QuantityRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.SellableResponse;

interface InventoryInternalApi {

    SellableResponse changeQuantity(UUID providerId, UUID roomId, QuantityRequest request);
}
