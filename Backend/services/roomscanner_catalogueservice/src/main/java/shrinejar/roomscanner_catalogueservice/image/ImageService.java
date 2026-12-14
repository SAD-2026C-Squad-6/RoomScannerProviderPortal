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
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResultStatus;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageView;
import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi.RoomAccess;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;

/**
 * C5 Manage images (PP-ROOM-S05). Limits are Agreed (team): JPEG or PNG by content, at most 5 MB, at most
 * 10 per room. Positions run from 1 (the cover) to 10 without gaps; the database keeps them unique.
 *
 * Storage: the files are still kept in the Catalogue DB and served by this service. The guide moves them to
 * Cloudinary behind an Image Storage adapter (thumbnail and full size, storage keys only); that needs the
 * team's Cloudinary account and is the next step for this module.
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
        Optional<ImageResult> blocked = requireActive(roomId, providerId);
        if (blocked.isPresent()) {
            return blocked.get();
        }

        if (bytes == null || bytes.length == 0) {
            return ImageResult.failed(ImageResultStatus.INVALID, "file", "An image file is required");
        }
        if (bytes.length > maxBytes) {
            return ImageResult.failed(ImageResultStatus.FILE_TOO_LARGE, "file", "Images must be at most " + maxBytes / (1024 * 1024) + " MB");
        }
        Optional<String> contentType = ImageTypes.detect(bytes);
        if (contentType.isEmpty()) {
            return ImageResult.failed(ImageResultStatus.UNSUPPORTED_FILE, "file", "Only JPEG and PNG images are accepted");
        }

        // The room's row is locked, so two uploads cannot both see 9 images (R8); the unique position backs this up
        int count = imageRepository.countByRoom(roomId);
        if (count >= maxPerRoom) {
            return ImageResult.failed(ImageResultStatus.LIMIT_REACHED, "file", "A room can have at most " + maxPerRoom + " images");
        }

        UUID imageId = UUID.randomUUID();
        imageRepository.insert(imageId, roomId, bytes, contentType.get(), count + 1);
        return ImageResult.uploaded(imageRepository.findMeta(imageId)
            .orElseThrow(() -> new IllegalStateException("Image " + imageId + " disappeared inside its own transaction")));
    }

    @Override
    public ImageResult list(UUID providerId, UUID roomId) {
        if (roomExternalApi.accessFor(roomId, providerId) == RoomAccess.MISSING) {
            return ImageResult.notFound();
        }
        return ImageResult.images(imageRepository.findByRoom(roomId));
    }

    @Override
    @Transactional
    public ImageResult reorder(UUID providerId, UUID roomId, ImageOrderForm form) {
        Optional<ImageResult> blocked = requireActive(roomId, providerId);
        if (blocked.isPresent()) {
            return blocked.get();
        }

        List<ImageView> current = imageRepository.findByRoom(roomId);
        Set<UUID> currentIds = current.stream().map(ImageView::imageId).collect(Collectors.toSet());

        // The new order must list exactly the room's current image ids
        List<UUID> requested = form == null || form.imageIds() == null ? List.of() : form.imageIds();
        if (requested.size() != currentIds.size()
            || new HashSet<>(requested).size() != requested.size()
            || !currentIds.containsAll(requested)) {
            return ImageResult.failed(ImageResultStatus.INVALID, "imageIds", "List every image of the room exactly once, in the new order");
        }

        for (int index = 0; index < requested.size(); index++) {
            imageRepository.updatePosition(requested.get(index), index + 1);
        }
        return ImageResult.images(imageRepository.findByRoom(roomId));
    }

    @Override
    @Transactional
    public ImageResult delete(UUID providerId, UUID roomId, UUID imageId) {
        Optional<ImageResult> blocked = requireActive(roomId, providerId);
        if (blocked.isPresent()) {
            return blocked.get();
        }

        Optional<ImageView> image = imageRepository.findMeta(imageId);
        if (image.isEmpty() || !image.get().roomId().equals(roomId)) {
            return ImageResult.notFound();
        }

        imageRepository.delete(imageId);

        // Close the gap left by the deleted image: positions stay 1..n
        List<ImageView> remaining = imageRepository.findByRoom(roomId);
        for (int index = 0; index < remaining.size(); index++) {
            if (remaining.get(index).position() != index + 1) {
                imageRepository.updatePosition(remaining.get(index).imageId(), index + 1);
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

    // C5 step 1: the room belongs to the provider and is ACTIVE. Its row stays locked until this change commits,
    // so changes to one room's images take turns and the room cannot be archived halfway through (R8)
    private Optional<ImageResult> requireActive(UUID roomId, UUID providerId) {
        return switch (roomExternalApi.lockForChange(roomId, providerId)) {
            case MISSING -> Optional.of(ImageResult.notFound());
            case NOT_ACTIVE -> Optional.of(ImageResult.failed(ImageResultStatus.STATE_CONFLICT, "room",
                "Images can be changed only on an active room"));
            case ACTIVE -> Optional.empty();
        };
    }
}
