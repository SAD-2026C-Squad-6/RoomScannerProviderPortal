package shrinejar.roomscanner_catalogueservice.image.storage;

import java.time.Duration;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.shared.web.ApiError;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;

/**
 * Serves the files LocalImageStorage keeps; with Cloudinary this endpoint does not exist. Public, as the CDN is.
 * Both ids must be UUIDs, so a path can never lead outside the image folder.
 */
@RestController
@RequestMapping(ApiPaths.CATALOGUE + "/images")
@ConditionalOnProperty(name = "app.images.storage", havingValue = "local")
class LocalImageController {

    private final LocalImageStorage localImageStorage;

    LocalImageController(LocalImageStorage localImageStorage) {
        this.localImageStorage = localImageStorage;
    }

    @GetMapping("/{roomId}/{imageId}/thumb")
    ResponseEntity<?> thumbnail(@PathVariable UUID roomId, @PathVariable UUID imageId) {
        return serve(roomId, imageId, true);
    }

    @GetMapping("/{roomId}/{imageId}/full")
    ResponseEntity<?> full(@PathVariable UUID roomId, @PathVariable UUID imageId) {
        return serve(roomId, imageId, false);
    }

    // An image id always points to the same picture, so browsers may keep it for long
    private ResponseEntity<?> serve(UUID roomId, UUID imageId, boolean thumbnail) {
        return localImageStorage.read(roomId + "/" + imageId, thumbnail)
            .<ResponseEntity<?>>map(image -> ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(image.bytes()))
            .orElseGet(() -> ApiError.response(ErrorCode.NOT_FOUND, "Image not found."));
    }
}
