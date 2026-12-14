package shrinejar.roomscanner_catalogueservice.room;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.room.dto.RoomAmenitiesForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomPatchForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;

/** Room operations for this module's controller only. */
interface RoomInternalApi {

    /** C3: saves the room as DRAFT and announces room.created to Booking and payment. */
    RoomResult createRoom(UUID providerId, RoomForm form);

    /** C8: the branch's DRAFT, ACTIVE and ARCHIVE_PENDING rooms; empty when the branch is not the provider's. */
    Optional<List<RoomView>> listRooms(UUID providerId, UUID branchId);

    /** C8: one room; an archived room is returned read-only, marked ARCHIVED. */
    RoomResult getRoom(UUID providerId, UUID roomId);

    /** C4: name, type or capacity of an ACTIVE room. */
    RoomResult patchRoom(UUID providerId, UUID roomId, RoomPatchForm form);

    /** C6: replaces the ACTIVE room's amenity set. */
    RoomResult replaceAmenities(UUID providerId, UUID roomId, RoomAmenitiesForm form);

    /** C7: marks the ACTIVE room ARCHIVE_PENDING and asks Booking and payment to close it. */
    RoomResult requestArchive(UUID providerId, UUID roomId);
}
