package shrinejar.roomscanner_catalogueservice.room.dto;

import java.util.Map;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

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

    public static RoomResult conflict(Map<String, FieldError> errors) {
        return new RoomResult(RoomResultStatus.CONFLICT, null, errors);
    }

    /** Success with nothing to return (e.g. the room was archived). */
    public static RoomResult done() {
        return new RoomResult(RoomResultStatus.SUCCESS, null, Map.of());
    }

    public static RoomResult notFound() {
        return new RoomResult(RoomResultStatus.NOT_FOUND, null, Map.of());
    }
}
