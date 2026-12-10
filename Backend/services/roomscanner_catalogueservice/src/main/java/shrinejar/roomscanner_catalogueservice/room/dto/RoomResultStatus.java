package shrinejar.roomscanner_catalogueservice.room.dto;

public enum RoomResultStatus {
    SUCCESS,
    INVALID_FORM,
    NOT_FOUND,
    /** The request is valid but the room's current state blocks it (e.g. active bookings on delete). */
    CONFLICT
}
