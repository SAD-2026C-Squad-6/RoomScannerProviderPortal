package shrinejar.roomscanner_catalogueservice.image.dto;

import java.util.Map;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/** Outcome of an image operation. On success it carries the room's images as they are now. */
public record ImageResult(
    ImageResultStatus status,
    RoomImages images,
    Map<String, FieldError> errors) {

    public static ImageResult success(RoomImages images) {
        return new ImageResult(ImageResultStatus.SUCCESS, images, Map.of());
    }

    public static ImageResult failed(ImageResultStatus status, String field, String message) {
        return new ImageResult(status, null, Map.of(field, new FieldError(status.name(), message)));
    }

    public static ImageResult notFound() {
        return new ImageResult(ImageResultStatus.NOT_FOUND, null, Map.of());
    }
}
