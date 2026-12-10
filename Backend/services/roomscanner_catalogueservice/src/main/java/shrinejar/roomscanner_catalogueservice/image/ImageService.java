package shrinejar.roomscanner_catalogueservice.image;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageData;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageOrderForm;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageView;
import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;
import shrinejar.roomscanner_catalogueservice.shared.helper.Report;

/**
 * CAT-5 room images (PP-ROOM-S05) and CAT-13 serving them.
 * Limits are team-defined (PP SRS 2.4): JPEG/PNG only, at most max-bytes each, at most max-per-room per room.
 * Positions are 0-based and kept without gaps.
 */
@Service
class ImageService implements ImageInternalApi, ImageExternalApi {

    private final ImageRepository imageRepository;
    private final RoomExternalApi roomExternalApi;
    private final long maxBytes;
    private final int maxPerRoom;

    ImageService(
        ImageRepository imageRepository,
        RoomExternalApi roomExternalApi,
        @Value("${app.images.max-bytes:5242880}") long maxBytes,
        @Value("${app.images.max-per-room:10}") int maxPerRoom) {
        this.imageRepository = imageRepository;
        this.roomExternalApi = roomExternalApi;
        this.maxBytes = maxBytes;
        this.maxPerRoom = maxPerRoom;
    }

    @Override
    @Transactional
    public ImageResult upload(UUID providerId, UUID roomId, byte[] bytes) {
        if (!roomExternalApi.isOwnedBy(roomId, providerId)) {
            return ImageResult.notFound();
        }

        Map<String, FieldError> errors = new LinkedHashMap<>();
        Optional<String> contentType = ImageTypes.detect(bytes);
        if (bytes == null || bytes.length == 0) {
            Report.error(errors, "file", "REQUIRED", "An image file is required");
        } else if (bytes.length > maxBytes) {
            Report.error(errors, "file", "TOO_LARGE", "Images must be at most " + maxBytes / (1024 * 1024) + " MB");
        } else if (contentType.isEmpty()) {
            Report.error(errors, "file", "UNSUPPORTED_TYPE", "Only JPEG and PNG images are accepted");
        }
        if (!errors.isEmpty()) {
            return ImageResult.invalid(errors);
        }

        imageRepository.lockRoomImages(roomId);
        int count = imageRepository.countByRoom(roomId);
        if (count >= maxPerRoom) {
            Report.error(errors, "file", "TOO_MANY_IMAGES", "A room can have at most " + maxPerRoom + " images");
            return ImageResult.invalid(errors);
        }

        UUID imageId = UUID.randomUUID();
        imageRepository.insert(imageId, roomId, bytes, contentType.get(), count);
        return ImageResult.uploaded(imageRepository.findMeta(imageId)
            .orElseThrow(() -> new IllegalStateException("Image " + imageId + " disappeared inside its own transaction")));
    }

    @Override
    public ImageResult list(UUID providerId, UUID roomId) {
        if (!roomExternalApi.isOwnedBy(roomId, providerId)) {
            return ImageResult.notFound();
        }
        return ImageResult.images(imageRepository.findByRoom(roomId));
    }

    @Override
    @Transactional
    public ImageResult reorder(UUID providerId, UUID roomId, ImageOrderForm form) {
        if (!roomExternalApi.isOwnedBy(roomId, providerId)) {
            return ImageResult.notFound();
        }

        imageRepository.lockRoomImages(roomId);
        List<ImageView> current = imageRepository.findByRoom(roomId);
        Set<UUID> currentIds = current.stream().map(ImageView::imageId).collect(Collectors.toSet());

        // The new order must list every image of the room exactly once
        List<UUID> requested = form == null || form.imageIds() == null ? List.of() : form.imageIds();
        if (requested.size() != currentIds.size()
            || new HashSet<>(requested).size() != requested.size()
            || !currentIds.containsAll(requested)) {
            Map<String, FieldError> errors = new LinkedHashMap<>();
            Report.error(errors, "imageIds", "MUST_LIST_ALL_IMAGES", "List every image of the room exactly once, in the new order");
            return ImageResult.invalid(errors);
        }

        for (int position = 0; position < requested.size(); position++) {
            imageRepository.updatePosition(requested.get(position), position);
        }
        return ImageResult.images(imageRepository.findByRoom(roomId));
    }

    @Override
    @Transactional
    public ImageResult delete(UUID providerId, UUID roomId, UUID imageId) {
        if (!roomExternalApi.isOwnedBy(roomId, providerId)) {
            return ImageResult.notFound();
        }

        imageRepository.lockRoomImages(roomId);
        Optional<ImageView> image = imageRepository.findMeta(imageId);
        if (image.isEmpty() || !image.get().roomId().equals(roomId)) {
            return ImageResult.notFound();
        }

        imageRepository.delete(imageId);

        // Close the gap left by the deleted image
        List<ImageView> remaining = imageRepository.findByRoom(roomId);
        for (int position = 0; position < remaining.size(); position++) {
            if (remaining.get(position).position() != position) {
                imageRepository.updatePosition(remaining.get(position).imageId(), position);
            }
        }
        return ImageResult.images(imageRepository.findByRoom(roomId));
    }

    @Override
    public Optional<ImageData> fetch(UUID imageId) {
        return imageRepository.findData(imageId);
    }

    @Override
    public Map<UUID, List<ImageSummary>> summariesFor(Collection<UUID> roomIds) {
        return imageRepository.findByRooms(roomIds).stream()
            .collect(Collectors.groupingBy(
                ImageView::roomId,
                LinkedHashMap::new,
                Collectors.mapping(image -> new ImageSummary(image.imageId(), image.url(), image.position()),
                    Collectors.toList())));
    }
}
