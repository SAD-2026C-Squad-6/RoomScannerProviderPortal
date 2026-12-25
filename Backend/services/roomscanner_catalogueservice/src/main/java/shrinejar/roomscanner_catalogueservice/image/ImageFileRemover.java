package shrinejar.roomscanner_catalogueservice.image;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorage;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorageException;

/**
 * Deletes an image's files after its row is gone for good (R12): the other way round, a failed commit would leave a
 * row whose picture no longer loads.
 */
@Component
class ImageFileRemover {

    private static final Logger log = LoggerFactory.getLogger(ImageFileRemover.class);

    private final ImageStorage imageStorage;

    ImageFileRemover(ImageStorage imageStorage) {
        this.imageStorage = imageStorage;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void deleteFiles(ImageDeletedEvent deleted) {
        try {
            imageStorage.delete(deleted.storageKey());
        } catch (ImageStorageException ex) {
            // The provider already sees the image as deleted; the daily clean-up removes the files later
            log.warn("Files of deleted image {} stay until the daily clean-up", deleted.storageKey(), ex);
        }
    }
}
