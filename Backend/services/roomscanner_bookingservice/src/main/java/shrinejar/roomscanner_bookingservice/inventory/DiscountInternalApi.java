package shrinejar.roomscanner_bookingservice.inventory;

import java.util.UUID;

import shrinejar.roomscanner_bookingservice.inventory.dto.AssignPackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.CreatePackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.DiscountPackageResponse;
import shrinejar.roomscanner_bookingservice.inventory.dto.RoomPolicyResponse;
import shrinejar.roomscanner_bookingservice.inventory.dto.UpdatePackageRequest;
import shrinejar.roomscanner_bookingservice.shared.dto.Page;

interface DiscountInternalApi {

    /** Running and cancelled packages, the newest first. */
    Page<DiscountPackageResponse> list(UUID providerId);

    DiscountPackageResponse create(UUID providerId, CreatePackageRequest request);

    /** Counts for new quotes only: a quote or booking already made keeps its price. */
    DiscountPackageResponse update(UUID providerId, UUID packageId, UpdatePackageRequest request);

    /** Its rooms go back to full price. Cancelling again changes nothing. */
    DiscountPackageResponse cancel(UUID providerId, UUID packageId);

    /** Every room on sale. */
    Page<RoomPolicyResponse> listRooms(UUID providerId);

    /** A room has one package at most, so this replaces the one it has. */
    RoomPolicyResponse assign(UUID providerId, UUID roomId, AssignPackageRequest request);
}
