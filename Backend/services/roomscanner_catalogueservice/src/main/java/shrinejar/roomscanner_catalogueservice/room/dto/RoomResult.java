package shrinejar.roomscanner_catalogueservice.room.dto;

import java.util.Map;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/** On STATE_CONFLICT, room holds the current data so the client can show it (Shared rules, "Concurrent edits"). */
public record RoomResult(
    RoomResultStatus status,
    RoomView room,
    Map<String, FieldError> errors) {

    public static RoomResult success(RoomView room) {
        return new RoomResult(RoomResultStatus.SUCCESS, room, Map.of());
    }

    public static RoomResult invalid(Map<String, FieldError> errors) {
        return new RoomResult(RoomResultStatus.INVALID_FORM, null, errors);
    }

    public static RoomResult notFound() {
        return new RoomResult(RoomResultStatus.NOT_FOUND, null, Map.of());
    }

    public static RoomResult conflict(RoomView current, Map<String, FieldError> errors) {
        return new RoomResult(RoomResultStatus.STATE_CONFLICT, current, errors);
    }
}
