package shrinejar.roomscanner_catalogueservice.image;

import java.util.UUID;

/**
 * Path that serves an image (CAT-13). Relative to this service; the API Gateway will add its
 * own route prefix in front, so clients should treat it as a path under the gateway's base URL.
 */
final class ImageUrls {

    private ImageUrls() {}

    static String of(UUID imageId) {
        return "/images/" + imageId;
    }
}
