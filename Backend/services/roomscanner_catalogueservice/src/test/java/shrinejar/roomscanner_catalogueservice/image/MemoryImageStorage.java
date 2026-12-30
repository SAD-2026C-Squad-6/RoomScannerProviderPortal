package shrinejar.roomscanner_catalogueservice.image;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.annotation.Primary;

import shrinejar.roomscanner_catalogueservice.image.storage.ImageFiles;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageLinks;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorage;

/** Stands in for Cloudinary in tests that upload: keeps the files in memory, so a test can read them back by link. */
@Primary
public class MemoryImageStorage implements ImageStorage {

    private final Map<String, byte[]> filesByLink = new ConcurrentHashMap<>();

    @Override
    public void store(String storageKey, ImageFiles files) {
        ImageLinks links = linksFor(storageKey, files.contentType());
        filesByLink.put(links.thumbnailUrl(), files.thumbnail());
        filesByLink.put(links.fullUrl(), files.full());
    }

    @Override
    public void delete(String storageKey) {
        ImageLinks links = linksFor(storageKey, null);
        filesByLink.remove(links.thumbnailUrl());
        filesByLink.remove(links.fullUrl());
    }

    @Override
    public ImageLinks linksFor(String storageKey, String contentType) {
        return new ImageLinks("memory:" + storageKey + "-thumb", "memory:" + storageKey + "-full");
    }

    @Override
    public Set<String> keysStoredBefore(Instant moment) {
        return Set.of();
    }

    /** The file behind a link, or null when it is not stored. */
    public byte[] fileAt(String link) {
        return filesByLink.get(link);
    }
}
