package shrinejar.roomscanner_catalogueservice.image;

import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageOrderForm;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;

/** Image operations for this module's controller only. */
interface ImageInternalApi {

    ImageResult upload(UUID providerId, UUID roomId, byte[] bytes);

    ImageResult list(UUID providerId, UUID roomId);

    ImageResult reorder(UUID providerId, UUID roomId, ImageOrderForm form);

    ImageResult delete(UUID providerId, UUID roomId, UUID imageId);
}
