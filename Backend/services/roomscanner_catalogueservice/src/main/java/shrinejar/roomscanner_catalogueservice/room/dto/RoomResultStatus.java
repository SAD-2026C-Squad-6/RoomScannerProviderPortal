package shrinejar.roomscanner_catalogueservice.room.dto;

public enum RoomResultStatus {
    SUCCESS,
    INVALID_FORM,
    NOT_FOUND,
    /** Not allowed in the room's current state (e.g. not ACTIVE), or a stale version. */
    STATE_CONFLICT
}
