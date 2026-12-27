package shrinejar.roomscanner_catalogueservice.room;

import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.room.dto.RoomDetail;
import shrinejar.roomscanner_catalogueservice.room.dto.ArchivedRoomView;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomPatchForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;
import shrinejar.roomscanner_catalogueservice.shared.paging.CursorPage;
import shrinejar.roomscanner_catalogueservice.shared.paging.PageRequest;

/** Room operations for this module's controller only. */
interface RoomInternalApi {

    /** C3: saves the room as DRAFT and announces room.created to Booking and payment. */
    RoomResult createRoom(UUID providerId, UUID branchId, RoomForm form);

    /** C8: the provider's DRAFT, ACTIVE and ARCHIVE_PENDING rooms; branchId and status narrow the list, or are null. */
    CursorPage<RoomView> listRooms(UUID providerId, UUID branchId, RoomStatus status, PageRequest page);

    /** C8: one room that is not archived. */
    RoomResult getRoom(UUID providerId, UUID roomId);

    /** C8: one room that is not archived, with what it sells for from the read model when it is ACTIVE. */
    Optional<RoomDetail> getRoomDetail(UUID providerId, UUID roomId);

    /** C8: the provider's archived rooms, the latest first. */
    CursorPage<ArchivedRoomView> listArchivedRooms(UUID providerId, PageRequest page);

    /** C7, C8: one archived room, for example opened from a booking. */
    Optional<ArchivedRoomView> getArchivedRoom(UUID providerId, UUID roomId);

    /** C4, C6: name, type, capacity or amenities of an ACTIVE room. */
    RoomResult patchRoom(UUID providerId, UUID roomId, RoomPatchForm form);

    /** C7: marks the ACTIVE room ARCHIVE_PENDING and asks Booking and payment to close it. Safe to repeat. */
    RoomResult requestArchive(UUID providerId, UUID roomId);
}
