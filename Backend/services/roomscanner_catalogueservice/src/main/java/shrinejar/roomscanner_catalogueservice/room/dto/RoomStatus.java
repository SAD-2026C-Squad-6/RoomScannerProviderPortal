package shrinejar.roomscanner_catalogueservice.room.dto;

/**
 * DRAFT until Booking and payment accepts the room's price and quantity (room.sellable).
 * ACTIVE rooms are searchable and editable. ARCHIVE_PENDING while Booking closes the room (shown as "Archiving").
 * Archived rooms have no status: they are a separate list, see {@link ArchivedRoomView}.
 */
public enum RoomStatus {
    DRAFT,
    ACTIVE,
    ARCHIVE_PENDING
}
