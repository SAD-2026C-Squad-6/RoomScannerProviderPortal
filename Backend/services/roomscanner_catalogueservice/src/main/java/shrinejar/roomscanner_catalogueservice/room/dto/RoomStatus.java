package shrinejar.roomscanner_catalogueservice.room.dto;

/**
 * DRAFT until Booking and payment accepts the room's price and quantity (room.sellable).
 * ACTIVE rooms are searchable and editable. ARCHIVE_PENDING while Booking closes the room (shown as "Archiving").
 * ARCHIVED only appears when an archived room is opened by its id, from a booking.
 */
public enum RoomStatus {
    DRAFT,
    ACTIVE,
    ARCHIVE_PENDING,
    ARCHIVED
}
