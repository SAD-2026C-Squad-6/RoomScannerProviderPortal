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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageOrderForm;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResultStatus;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageView;
import shrinejar.roomscanner_catalogueservice.image.dto.RoomImages;
import shrinejar.roomscanner_catalogueservice.image.helper.ImageResizer;
import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageFiles;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageLinks;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorage;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorageException;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi.RoomAccess;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;

/**
 * C5 Manage images (PP-ROOM-S05). Limits are Agreed (team): JPEG or PNG by content, at most 5 MB, at most
 * 10 per room. Positions run from 1 (the cover) to 10 without gaps; the database keeps them unique.
 *
 * The files are kept by the {@link ImageStorage} in two sizes; a row holds only their storage key. A file is saved
 * before its row and deleted after it, so a row never points to a missing file (R12).
 */
@Service
class ImageService implements ImageInternalApi, ImageExternalApi {

    private static final Logger log = LoggerFactory.getLogger(ImageService.class);

    private final ImageRepository imageRepository;
    private final RoomExternalApi roomExternalApi;
    private final ImageStorage imageStorage;
    private final ApplicationEventPublisher events;
    private final long maxBytes;
    private final int maxPerRoom;

    ImageService(
        ImageRepository imageRepository,
        RoomExternalApi roomExternalApi,
        ImageStorage imageStorage,
        ApplicationEventPublisher events,
        @Value("${app.images.max-bytes:5242880}") long maxBytes,
        @Value("${app.images.max-per-room:10}") int maxPerRoom) {
        this.imageRepository = imageRepository;
        this.roomExternalApi = roomExternalApi;
        this.imageStorage = imageStorage;
        this.events = events;
        this.maxBytes = maxBytes;
        this.maxPerRoom = maxPerRoom;
    }

    @Override
    @Transactional
    public ImageResult upload(UUID providerId, UUID roomId, byte[] bytes) {
        // Checked before the file, but not locked yet: resizing takes a moment and must not hold up the room
        Optional<ImageResult> blocked = blockedBy(roomExternalApi.accessFor(roomId, providerId));
        if (blocked.isPresent()) {
            return blocked.get();
        }

        if (bytes == null || bytes.length == 0) {
            return ImageResult.failed(ImageResultStatus.NO_FILE, "file", "Attach one image file");
        }
        if (bytes.length > maxBytes) {
            return ImageResult.failed(ImageResultStatus.FILE_TOO_LARGE, "file", "Images must be at most " + maxBytes / (1024 * 1024) + " MB");
        }
        Optional<String> contentType = ImageTypes.detect(bytes);
        if (contentType.isEmpty()) {
            return ImageResult.failed(ImageResultStatus.UNSUPPORTED_FILE, "file", "Only JPEG and PNG images are accepted");
        }
        Optional<ImageFiles> files = ImageResizer.resize(bytes, contentType.get());
        if (files.isEmpty()) {
            return ImageResult.failed(ImageResultStatus.UNSUPPORTED_FILE, "file", "The file is damaged or cannot be read as an image");
        }

        blocked = requireActive(roomId, providerId);
        if (blocked.isPresent()) {
            return blocked.get();
        }
        // The room's row is locked, so two uploads cannot both see 9 images (R8); the unique position backs this up
        int count = imageRepository.countByRoom(roomId);
        if (count >= maxPerRoom) {
            return ImageResult.failed(ImageResultStatus.LIMIT_REACHED, "file", "A room can have at most " + maxPerRoom + " images");
        }

        UUID imageId = UUID.randomUUID();
        String storageKey = roomId + "/" + imageId;
        try {
            imageStorage.store(storageKey, files.get());
        } catch (ImageStorageException ex) {
            log.warn("Image storage did not take an upload for room {}", roomId, ex);
            return ImageResult.failed(ImageResultStatus.STORAGE_UNAVAILABLE, "file", "The image storage is not available");
        }
        imageRepository.insert(imageId, roomId, storageKey, contentType.get(), count + 1);
        log.info("Image {} added to room {} at position {}", imageId, roomId, count + 1);
        return changed(roomId);
    }

    @Override
    public ImageResult list(UUID providerId, UUID roomId) {
        if (roomExternalApi.accessFor(roomId, providerId) == RoomAccess.MISSING) {
            return ImageResult.notFound();
        }
        return ImageResult.success(imagesOf(roomId, roomExternalApi.currentVersion(roomId).orElse(null)));
    }

    @Override
    @Transactional
    public ImageResult reorder(UUID providerId, UUID roomId, ImageOrderForm form) {
        Optional<ImageResult> blocked = requireActive(roomId, providerId);
        if (blocked.isPresent()) {
            return blocked.get();
        }

        // Only from the version the client last read (R7)
        Integer version = form == null ? null : form.version();
        if (version == null) {
            return ImageResult.failed(ImageResultStatus.INVALID, "version", "Send the room version you last read");
        }
        if (!version.equals(roomExternalApi.currentVersion(roomId).orElse(null))) {
            return ImageResult.failed(ImageResultStatus.STATE_CONFLICT, "version", "The room was changed since you read it");
        }

        List<ImageView> current = imageRepository.findByRoom(roomId);
        Set<UUID> currentIds = current.stream().map(ImageView::imageId).collect(Collectors.toSet());

        // The new order must list exactly the room's current image ids
        List<UUID> requested = form.imageIds() == null ? List.of() : form.imageIds();
        if (requested.size() != currentIds.size()
            || new HashSet<>(requested).size() != requested.size()
            || !currentIds.containsAll(requested)) {
            return ImageResult.failed(ImageResultStatus.INVALID, "imageIds", "List every image of the room exactly once, in the new order");
        }

        for (int index = 0; index < requested.size(); index++) {
            imageRepository.updatePosition(requested.get(index), index + 1);
        }
        log.info("Images of room {} reordered", roomId);
        return changed(roomId);
    }

    @Override
    @Transactional
    public ImageResult delete(UUID providerId, UUID roomId, UUID imageId) {
        Optional<ImageResult> blocked = requireActive(roomId, providerId);
        if (blocked.isPresent()) {
            return blocked.get();
        }

        Optional<ImageView> image = imageRepository.findById(imageId);
        if (image.isEmpty() || !image.get().roomId().equals(roomId)) {
            return ImageResult.notFound();
        }

        imageRepository.delete(imageId);
        events.publishEvent(new ImageDeletedEvent(image.get().storageKey()));
        log.info("Image {} deleted from room {}", imageId, roomId);

        // Close the gap left by the deleted image: positions stay 1..n
        List<ImageView> remaining = imageRepository.findByRoom(roomId);
        for (int index = 0; index < remaining.size(); index++) {
            if (remaining.get(index).position() != index + 1) {
                imageRepository.updatePosition(remaining.get(index).imageId(), index + 1);
            }
        }
        return changed(roomId);
    }

    @Override
    public Map<UUID, List<ImageSummary>> summariesFor(Collection<UUID> roomIds) {
        return imageRepository.findByRooms(roomIds).stream()
            .collect(Collectors.groupingBy(
                ImageView::roomId,
                LinkedHashMap::new,
                Collectors.mapping(this::toSummary, Collectors.toList())));
    }

    // Every change to the images raises the room's version, so an edit made from an older copy is refused
    private ImageResult changed(UUID roomId) {
        return ImageResult.success(imagesOf(roomId, roomExternalApi.raiseVersion(roomId)));
    }

    private RoomImages imagesOf(UUID roomId, Integer version) {
        return new RoomImages(roomId, imageRepository.findByRoom(roomId).stream().map(this::toSummary).toList(), version);
    }

    // Clients count positions from 0, as the contract does
    private ImageSummary toSummary(ImageView image) {
        ImageLinks links = imageStorage.linksFor(image.storageKey(), image.contentType());
        return new ImageSummary(image.imageId(), links.thumbnailUrl(), links.fullUrl(), image.contentType(), image.position() - 1);
    }

    // C5 step 1: the room belongs to the provider and is ACTIVE. Its row stays locked until this change commits,
    // so changes to one room's images take turns and the room cannot be archived halfway through (R8)
    private Optional<ImageResult> requireActive(UUID roomId, UUID providerId) {
        return blockedBy(roomExternalApi.lockForChange(roomId, providerId));
    }

    private static Optional<ImageResult> blockedBy(RoomAccess access) {
        return switch (access) {
            case MISSING -> Optional.of(ImageResult.notFound());
            case NOT_ACTIVE -> Optional.of(ImageResult.failed(ImageResultStatus.STATE_CONFLICT, "room",
                "Images can be changed only on an active room"));
            case ACTIVE -> Optional.empty();
        };
    }
}
