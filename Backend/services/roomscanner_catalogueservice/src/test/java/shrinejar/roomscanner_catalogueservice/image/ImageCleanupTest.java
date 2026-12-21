package shrinejar.roomscanner_catalogueservice.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorage;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorageException;

/** The two places that delete files: right after an image is deleted, and the daily clean-up. */
class ImageCleanupTest {

    private final ImageRepository imageRepository = mock(ImageRepository.class);
    private final ImageStorage imageStorage = mock(ImageStorage.class);
    private final OrphanImageJob job = new OrphanImageJob(imageRepository, imageStorage);
    private final ImageFileRemover remover = new ImageFileRemover(imageStorage);

    @Test
    void theDailyCleanUpDeletesOnlyFilesOlderThanADayThatNoRowUses() {
        when(imageStorage.keysStoredBefore(any())).thenReturn(Set.of("room/used", "room/orphan"));
        when(imageRepository.findUsedKeys(any())).thenReturn(Set.of("room/used"));

        job.deleteOrphanFiles();

        verify(imageStorage).delete("room/orphan");
        verify(imageStorage, never()).delete("room/used");
        ArgumentCaptor<Instant> before = ArgumentCaptor.forClass(Instant.class);
        verify(imageStorage).keysStoredBefore(before.capture());
        assertThat(Duration.between(before.getValue(), Instant.now())).isBetween(Duration.ofDays(1), Duration.ofDays(1).plusMinutes(1));
    }

    @Test
    void aProviderThatIsDownBreaksNeitherTheJobNorADelete() {
        doThrow(new ImageStorageException("down", null)).when(imageStorage).delete(any());
        when(imageStorage.keysStoredBefore(any())).thenThrow(new ImageStorageException("down", null));

        assertThatCode(job::deleteOrphanFiles).doesNotThrowAnyException();
        assertThatCode(() -> remover.deleteFiles(new ImageDeletedEvent("room/image"))).doesNotThrowAnyException();
    }
}
