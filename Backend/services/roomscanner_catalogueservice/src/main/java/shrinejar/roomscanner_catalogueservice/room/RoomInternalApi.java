package shrinejar.roomscanner_catalogueservice.room;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;

/** Room operations for this module's controller only. */
interface RoomInternalApi {

    RoomResult createRoom(UUID providerId, UUID branchId, RoomForm form);

    /** Empty when the branch does not exist or belongs to another provider. */
    Optional<List<RoomView>> listRooms(UUID providerId, UUID branchId);

    RoomResult getRoom(UUID providerId, UUID roomId);

    RoomResult updateRoom(UUID providerId, UUID roomId, RoomForm form);

    RoomResult addAmenity(UUID providerId, UUID roomId, String amenityCode);

    RoomResult removeAmenity(UUID providerId, UUID roomId, String amenityCode);

    /** CAT-8: apply one of the provider's active discount packages to the room (replaces any current one). */
    RoomResult assignPackage(UUID providerId, UUID roomId, UUID packageId);

    RoomResult removePackage(UUID providerId, UUID roomId);
}
