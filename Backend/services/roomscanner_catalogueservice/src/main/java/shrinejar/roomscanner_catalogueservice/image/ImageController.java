package shrinejar.roomscanner_catalogueservice.image;

import java.io.IOException;
import java.net.URI;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageOrderForm;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.Problems;

/** CAT-5: a provider manages a room's images. CAT-13: anyone can fetch an image by id. */
@RestController
class ImageController {

    private final ImageInternalApi imageInternalApi;

    ImageController(ImageInternalApi imageInternalApi) {
        this.imageInternalApi = imageInternalApi;
    }

    // Multipart upload with one part named "file"
    @PostMapping(path = "/rooms/{roomId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<?> upload(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @RequestPart(name = "file", required = false) MultipartFile file) throws IOException {

        byte[] bytes = file == null ? null : file.getBytes();
        ImageResult result = imageInternalApi.upload(providerId, roomId, bytes);
        return switch (result.status()) {
            case SUCCESS -> ResponseEntity.created(URI.create(result.image().url())).body(result.image());
            case INVALID -> Problems.of(HttpStatus.BAD_REQUEST, "The image was not accepted.", result.errors());
            case NOT_FOUND -> Problems.of(HttpStatus.NOT_FOUND, "Room not found.", null);
        };
    }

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
            .orElseGet(() -> Problems.of(HttpStatus.NOT_FOUND, "Image not found.", null));
    }

    private ResponseEntity<?> toListResponse(ImageResult result, String notFoundDetail) {
        return switch (result.status()) {
            case SUCCESS -> ResponseEntity.ok(result.images());
            case INVALID -> Problems.of(HttpStatus.BAD_REQUEST, "Some fields are invalid.", result.errors());
            case NOT_FOUND -> Problems.of(HttpStatus.NOT_FOUND, notFoundDetail, null);
        };
    }
}
