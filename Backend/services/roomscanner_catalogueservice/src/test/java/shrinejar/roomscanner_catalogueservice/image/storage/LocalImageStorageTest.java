package shrinejar.roomscanner_catalogueservice.image.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;

class LocalImageStorageTest {

    private static final ImageFiles FILES = new ImageFiles(ImageTypes.PNG, new byte[] { 1 }, new byte[] { 2, 2 });

    @TempDir
    private Path directory;

    @Test
    void keepsServesAndDeletesBothSizes() {
        LocalImageStorage storage = new LocalImageStorage(directory, "/images");
        storage.store("room/image", FILES);

        assertThat(storage.read("room/image", true).orElseThrow().bytes()).isEqualTo(FILES.thumbnail());
        assertThat(storage.read("room/image", false).orElseThrow().bytes()).isEqualTo(FILES.full());
        assertThat(storage.read("room/image", false).orElseThrow().contentType()).isEqualTo(ImageTypes.PNG);
        assertThat(storage.linksFor("room/image", ImageTypes.PNG)).isEqualTo(new ImageLinks("/images/room/image/thumb", "/images/room/image/full"));

        storage.delete("room/image");
        storage.delete("room/image");   // already gone is fine
        assertThat(storage.read("room/image", true)).isEmpty();
        assertThat(storage.read("room/image", false)).isEmpty();
    }

    @Test
    void listsOnlyOldImagesAndSkipsOtherFiles() throws IOException {
        LocalImageStorage storage = new LocalImageStorage(directory, "/images");
        storage.store("room/old", FILES);
        storage.store("room/new", FILES);
        Files.writeString(directory.resolve("notes.txt"), "mine");
        for (String name : List.of("room/old-full.png", "room/old-thumb.png", "notes.txt")) {
            Files.setLastModifiedTime(directory.resolve(name), FileTime.from(Instant.now().minus(Duration.ofDays(7))));
        }

        assertThat(storage.keysStoredBefore(Instant.now().minus(Duration.ofDays(1)))).containsExactly("room/old");
        assertThat(new LocalImageStorage(directory.resolve("not-there-yet"), "/images").keysStoredBefore(Instant.now())).isEmpty();
    }

    @Test
    void aFolderThatCannotTakeFilesIsAStorageFailure() throws IOException {
        Path file = Files.writeString(directory.resolve("a-file"), "not a folder");

        assertThatThrownBy(() -> new LocalImageStorage(file, "/images").store("room/image", FILES)).isInstanceOf(ImageStorageException.class);
    }
}
