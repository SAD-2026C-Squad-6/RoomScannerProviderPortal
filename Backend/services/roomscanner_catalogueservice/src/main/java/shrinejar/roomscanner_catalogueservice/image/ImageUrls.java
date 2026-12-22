package shrinejar.roomscanner_catalogueservice.image;

import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;

/**
 * Path that serves an image (CAT-13). Clients add the API Gateway's address in front. The contract asks for full
 * Cloudinary links with a separate thumbnail; those come with Cloudinary (#111).
 */
final class ImageUrls {

    private ImageUrls() {}

    static String of(UUID imageId) {
        return ApiPaths.CATALOGUE + "/images/" + imageId;
    }
}
