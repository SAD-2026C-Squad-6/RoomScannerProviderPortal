package shrinejar.roomscanner_catalogueservice.image.dto;

import java.util.List;
import java.util.Map;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/** Outcome of an image operation: one image (upload) or the room's images in order (list, reorder, delete). */
public record ImageResult(
    ImageResultStatus status,
    ImageView image,
    List<ImageView> images,
    Map<String, FieldError> errors) {

    public static ImageResult uploaded(ImageView image) {
        return new ImageResult(ImageResultStatus.SUCCESS, image, null, Map.of());
    }

    public static ImageResult images(List<ImageView> images) {
        return new ImageResult(ImageResultStatus.SUCCESS, null, images, Map.of());
    }

    public static ImageResult failed(ImageResultStatus status, String field, String message) {
        return new ImageResult(status, null, null, Map.of(field, new FieldError(status.name(), message)));
    }

    public static ImageResult notFound() {
        return new ImageResult(ImageResultStatus.NOT_FOUND, null, null, Map.of());
    }
}
