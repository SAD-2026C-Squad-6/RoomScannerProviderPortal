package shrinejar.roomscanner_catalogueservice.image;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

import org.springframework.http.CacheControl;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageOrderForm;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResultStatus;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiError;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** CAT-5: a provider manages a room's images. CAT-13: anyone can fetch an image by id. */
@RestController
@RequestMapping(ApiPaths.CATALOGUE)
class ImageController {

    private final ImageInternalApi imageInternalApi;
    private final IdempotencyExternalApi idempotencyExternalApi;

    ImageController(ImageInternalApi imageInternalApi, IdempotencyExternalApi idempotencyExternalApi) {
        this.imageInternalApi = imageInternalApi;
        this.idempotencyExternalApi = idempotencyExternalApi;
    }

    // Multipart upload with one part named "file"
    @PostMapping(path = "/rooms/{roomId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<?> upload(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestHeader(name = IdempotencyKeyHeader.NAME, required = false) String idempotencyKey,
        @PathVariable UUID roomId,
        @RequestPart(name = "file", required = false) MultipartFile file) throws IOException {

        byte[] bytes = file == null ? null : file.getBytes();
        ImageResult result = idempotencyExternalApi.once(
            new CreateRequest(providerId, idempotencyKey, "POST " + ApiPaths.CATALOGUE + "/rooms/" + roomId + "/images", bytes), ImageResult.class,
            uploaded -> uploaded.status() == ImageResultStatus.SUCCESS,
            () -> imageInternalApi.upload(providerId, roomId, bytes));
        if (result.status() == ImageResultStatus.SUCCESS) {
            return ResponseEntity.status(HttpStatus.CREATED).body(result.images());
        }
        return error(result, "Room not found.");
    }

    // Not in the API contract yet; the only way to see an archived room's images
    @GetMapping("/rooms/{roomId}/images")
    ResponseEntity<?> list(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        return toListResponse(imageInternalApi.list(providerId, roomId), "Room not found.");
    }

    @PutMapping("/rooms/{roomId}/images/order")
    ResponseEntity<?> reorder(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @RequestBody ImageOrderForm form) {

        return toListResponse(imageInternalApi.reorder(providerId, roomId, form), "Room not found.");
    }

    @DeleteMapping("/rooms/{roomId}/images/{imageId}")
    ResponseEntity<?> delete(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @PathVariable UUID imageId) {

        return toListResponse(imageInternalApi.delete(providerId, roomId, imageId), "Image not found.");
    }

    // Public: no provider header. An image id always points to the same bytes, so clients may cache it for long.
    @GetMapping("/images/{imageId}")
    ResponseEntity<?> fetch(@PathVariable UUID imageId) {
        return imageInternalApi.fetch(imageId)
            .<ResponseEntity<?>>map(image -> ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(image.bytes()))
            .orElseGet(() -> ApiError.response(ErrorCode.NOT_FOUND, "Image not found."));
    }

    private ResponseEntity<?> toListResponse(ImageResult result, String notFoundDetail) {
        if (result.status() == ImageResultStatus.SUCCESS) {
            return ResponseEntity.ok(result.images());
        }
        return error(result, notFoundDetail);
    }

    // Each outcome maps to the contract's error code and HTTP status
    private ResponseEntity<?> error(ImageResult result, String notFoundDetail) {
        return switch (result.status()) {
            case SUCCESS -> throw new IllegalStateException("Not an error");
            case NO_FILE -> ApiError.response(ErrorCode.MALFORMED_REQUEST, "The image upload is incomplete.", result.errors());
            case INVALID -> ApiError.response(ErrorCode.INVALID_VALUE, "Some fields are invalid.", result.errors());
            case NOT_FOUND -> ApiError.response(ErrorCode.NOT_FOUND, notFoundDetail);
            case STATE_CONFLICT -> ApiError.response(ErrorCode.VERSION_CONFLICT, "The images cannot be changed in the room's current state.",
                result.errors());
            case LIMIT_REACHED -> ApiError.response(ErrorCode.IMAGE_LIMIT_REACHED, "The room already has the maximum number of images.",
                result.errors());
            case FILE_TOO_LARGE -> ApiError.response(ErrorCode.PAYLOAD_TOO_LARGE, "The image is larger than the size limit.", result.errors());
            case UNSUPPORTED_FILE -> ApiError.response(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "Only JPEG and PNG images are accepted.", result.errors());
        };
    }
}
