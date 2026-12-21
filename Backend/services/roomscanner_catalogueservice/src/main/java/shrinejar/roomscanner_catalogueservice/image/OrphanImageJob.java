package shrinejar.roomscanner_catalogueservice.image;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorage;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorageException;

/**
 * B5 step 3: once a day, deletes stored files that no image row uses, left by an upload or a delete that stopped
 * halfway. Only files older than a day, so an upload still in progress is never touched (R12). Safe when several
 * instances run it at the same time.
 */
@Component
@ConditionalOnProperty("app.images.cleanup-enabled")
class OrphanImageJob {

    static final Duration MIN_AGE = Duration.ofDays(1);   // Agreed (team)

    private static final Logger log = LoggerFactory.getLogger(OrphanImageJob.class);

    private final ImageRepository imageRepository;
    private final ImageStorage imageStorage;

    OrphanImageJob(ImageRepository imageRepository, ImageStorage imageStorage) {
        this.imageRepository = imageRepository;
        this.imageStorage = imageStorage;
    }

    @Scheduled(cron = "${app.images.cleanup-cron}", zone = "Asia/Ho_Chi_Minh")
    void deleteOrphanFiles() {
        try {
            Set<String> orphans = new HashSet<>(imageStorage.keysStoredBefore(Instant.now().minus(MIN_AGE)));
            orphans.removeAll(imageRepository.findUsedKeys(orphans));
            orphans.forEach(imageStorage::delete);
            log.info("Deleted the files of {} images that no room uses", orphans.size());
        } catch (ImageStorageException ex) {
            log.warn("The image clean-up stopped early and runs again tomorrow", ex);
        }
    }
}
