package shrinejar.roomscanner_catalogueservice.image.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageData;
import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;

/**
 * Keeps image files in a folder on this machine, for working without a Cloudinary account. LocalImageController
 * serves them. Not for the deployment: other instances of the service would not see the files.
 */
@Component
@ConditionalOnProperty(name = "app.images.storage", havingValue = "local")
class LocalImageStorage implements ImageStorage {

    private final Path directory;
    private final String baseUrl;

    LocalImageStorage(
        @Value("${app.images.local.directory}") Path directory,
        @Value("${app.images.local.base-url}") String baseUrl) {
        this.directory = directory;
        this.baseUrl = baseUrl;
    }

    @Override
    public void store(String storageKey, ImageFiles files) {
        String extension = FileNames.extension(files.contentType());
        try {
            Path full = directory.resolve(FileNames.full(storageKey) + extension);
            Files.createDirectories(full.getParent());
            Files.write(full, files.full());
            Files.write(directory.resolve(FileNames.thumb(storageKey) + extension), files.thumbnail());
        } catch (IOException ex) {
            throw new ImageStorageException("The image folder could not take the files", ex);
        }
    }

    @Override
    public void delete(String storageKey) {
        try {
            for (String contentType : List.of(ImageTypes.JPEG, ImageTypes.PNG)) {
                Files.deleteIfExists(directory.resolve(FileNames.full(storageKey) + FileNames.extension(contentType)));
                Files.deleteIfExists(directory.resolve(FileNames.thumb(storageKey) + FileNames.extension(contentType)));
            }
        } catch (IOException ex) {
            throw new ImageStorageException("The image files could not be deleted", ex);
        }
    }

    @Override
    public ImageLinks linksFor(String storageKey, String contentType) {
        return new ImageLinks(baseUrl + "/" + storageKey + "/thumb", baseUrl + "/" + storageKey + "/full");
    }

    @Override
    public Set<String> keysStoredBefore(Instant moment) {
        Set<String> keys = new HashSet<>();
        if (!Files.isDirectory(directory)) {
            return keys;
        }
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = directory.relativize(file).toString().replace('\\', '/').replaceFirst("\\.[a-z]+$", "");
                if (Files.getLastModifiedTime(file).toInstant().isBefore(moment)) {
                    FileNames.keyOf(name).ifPresent(keys::add);
                }
            }
        } catch (IOException | UncheckedIOException ex) {
            throw new ImageStorageException("The image folder could not be read", ex);
        }
        return keys;
    }

    /** One stored file; empty when there is none. */
    Optional<ImageData> read(String storageKey, boolean thumbnail) {
        String name = thumbnail ? FileNames.thumb(storageKey) : FileNames.full(storageKey);
        for (String contentType : List.of(ImageTypes.JPEG, ImageTypes.PNG)) {
            Path file = directory.resolve(name + FileNames.extension(contentType));
            if (Files.isRegularFile(file)) {
                try {
                    return Optional.of(new ImageData(contentType, Files.readAllBytes(file)));
                } catch (IOException ex) {
                    throw new ImageStorageException("The image file could not be read", ex);
                }
            }
        }
        return Optional.empty();
    }
}
