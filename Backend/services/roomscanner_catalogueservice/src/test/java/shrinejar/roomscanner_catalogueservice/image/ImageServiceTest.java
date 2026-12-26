package shrinejar.roomscanner_catalogueservice.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageOrderForm;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResultStatus;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageView;
import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageLinks;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorage;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorageException;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi.RoomAccess;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;

class ImageServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final UUID OTHER_PROVIDER = UUID.randomUUID();
    private static final UUID ROOM = UUID.randomUUID();
    private static final UUID DRAFT_ROOM = UUID.randomUUID();
    private static final byte[] PNG = TestImages.png(20, 10);
    private static final byte[] JPEG = TestImages.jpeg(20, 10);
    private static final int MAX_BYTES = 2000;
    private static final byte[] GIF = { 'G', 'I', 'F', '8', '9', 'a', 1, 2 };

    private ImageRepository imageRepository;
    private RoomExternalApi roomExternalApi;
    private ImageStorage imageStorage;
    private ApplicationEventPublisher events;
    private ImageService imageService;

    @BeforeEach
    void setUp() {
        imageRepository = mock(ImageRepository.class);
        roomExternalApi = mock(RoomExternalApi.class);
        imageStorage = mock(ImageStorage.class);
        events = mock(ApplicationEventPublisher.class);
        when(imageStorage.linksFor(any(), any())).thenAnswer(call -> new ImageLinks(call.getArgument(0) + "-t", call.getArgument(0) + "-f"));
        when(roomExternalApi.accessFor(ROOM, PROVIDER)).thenReturn(RoomAccess.ACTIVE);
        when(roomExternalApi.lockForChange(ROOM, PROVIDER)).thenReturn(RoomAccess.ACTIVE);
        when(roomExternalApi.accessFor(ROOM, OTHER_PROVIDER)).thenReturn(RoomAccess.MISSING);
        when(roomExternalApi.lockForChange(ROOM, OTHER_PROVIDER)).thenReturn(RoomAccess.MISSING);
        when(roomExternalApi.accessFor(DRAFT_ROOM, PROVIDER)).thenReturn(RoomAccess.NOT_ACTIVE);
        when(roomExternalApi.lockForChange(DRAFT_ROOM, PROVIDER)).thenReturn(RoomAccess.NOT_ACTIVE);
        when(roomExternalApi.currentVersion(ROOM)).thenReturn(Optional.of(4));
        when(roomExternalApi.raiseVersion(ROOM)).thenReturn(5);
        imageService = new ImageService(imageRepository, roomExternalApi, imageStorage, events, MAX_BYTES, 3);   // tiny limits for the tests

        when(imageRepository.findById(any())).thenAnswer(inv -> Optional.of(view(inv.getArgument(0), ROOM, 1)));
    }

    private static ImageView view(UUID imageId, UUID roomId, int position) {
        return new ImageView(imageId, roomId, roomId + "/" + imageId, ImageTypes.PNG, position);
    }

    @Test
    void detectsTypeFromBytesNotFromTheClient() {
        assertThat(ImageTypes.detect(PNG)).contains(ImageTypes.PNG);
        assertThat(ImageTypes.detect(JPEG)).contains(ImageTypes.JPEG);
        assertThat(ImageTypes.detect(GIF)).isEmpty();
        assertThat(ImageTypes.detect(new byte[0])).isEmpty();
    }

    @Test
    void uploadAppendsAfterExistingImages() {
        when(imageRepository.countByRoom(ROOM)).thenReturn(2);

        ImageResult result = imageService.upload(PROVIDER, ROOM, JPEG);

        assertThat(result.status()).isEqualTo(ImageResultStatus.SUCCESS);
        verify(roomExternalApi).lockForChange(ROOM, PROVIDER);   // not accessFor: an archive must wait (R8)
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        InOrder order = inOrder(imageStorage, imageRepository);
        order.verify(imageStorage).store(key.capture(), argThat(files -> files.contentType().equals(ImageTypes.JPEG)));   // the files first (R12)
        order.verify(imageRepository).insert(any(), eq(ROOM), eq(key.getValue()), eq(ImageTypes.JPEG), eq(3));   // positions start at 1
        assertThat(key.getValue()).startsWith(ROOM + "/");
        assertThat(result.images().version()).isEqualTo(5);
    }

    @Test
    void savesNothingWhenTheStorageIsDown() {
        doThrow(new ImageStorageException("down", null)).when(imageStorage).store(any(), any());

        assertThat(imageService.upload(PROVIDER, ROOM, PNG).status()).isEqualTo(ImageResultStatus.STORAGE_UNAVAILABLE);

        verify(imageRepository, never()).insert(any(), any(), any(), any(), anyInt());
        verify(roomExternalApi, never()).raiseVersion(any());
    }

    // The room was active when the upload began, but archived by the time it is locked
    @Test
    void refusesAnUploadToARoomArchivedMeanwhile() {
        when(roomExternalApi.lockForChange(ROOM, PROVIDER)).thenReturn(RoomAccess.NOT_ACTIVE);

        assertThat(imageService.upload(PROVIDER, ROOM, PNG).status()).isEqualTo(ImageResultStatus.STATE_CONFLICT);
        verify(imageStorage, never()).store(any(), any());
    }

    @Test
    void repliesCarryTheTwoLinksOfTheStorage() {
        UUID imageId = UUID.randomUUID();
        when(imageRepository.findByRoom(ROOM)).thenReturn(List.of(view(imageId, ROOM, 1)));

        ImageSummary image = imageService.list(PROVIDER, ROOM).images().images().get(0);
        assertThat(image.thumbnailUrl()).isEqualTo(ROOM + "/" + imageId + "-t");
        assertThat(image.fullUrl()).isEqualTo(ROOM + "/" + imageId + "-f");
    }

    @Test
    void rejectsUnsupportedEmptyAndOversizedFiles() {
        assertThat(imageService.upload(PROVIDER, ROOM, GIF).status()).isEqualTo(ImageResultStatus.UNSUPPORTED_FILE);
        assertThat(imageService.upload(PROVIDER, ROOM, new byte[0]).status()).isEqualTo(ImageResultStatus.NO_FILE);
        assertThat(imageService.upload(PROVIDER, ROOM, null).status()).isEqualTo(ImageResultStatus.NO_FILE);

        assertThat(imageService.upload(PROVIDER, ROOM, Arrays.copyOf(PNG, 20)).status()).isEqualTo(ImageResultStatus.UNSUPPORTED_FILE);   // damaged

        byte[] big = new byte[MAX_BYTES + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        assertThat(imageService.upload(PROVIDER, ROOM, big).status()).isEqualTo(ImageResultStatus.FILE_TOO_LARGE);

        verify(imageStorage, never()).store(any(), any());
        verify(imageRepository, never()).insert(any(), any(), any(), any(), anyInt());
    }

    @Test
    void rejectsUploadOverThePerRoomLimit() {
        when(imageRepository.countByRoom(ROOM)).thenReturn(3);

        ImageResult result = imageService.upload(PROVIDER, ROOM, PNG);

        assertThat(result.status()).isEqualTo(ImageResultStatus.LIMIT_REACHED);
        verify(imageStorage, never()).store(any(), any());
        verify(imageRepository, never()).insert(any(), any(), any(), any(), anyInt());
    }

    @Test
    void anotherProvidersRoomLooksMissing() {
        assertThat(imageService.upload(OTHER_PROVIDER, ROOM, PNG).status()).isEqualTo(ImageResultStatus.NOT_FOUND);
        assertThat(imageService.list(OTHER_PROVIDER, ROOM).status()).isEqualTo(ImageResultStatus.NOT_FOUND);
        assertThat(imageService.delete(OTHER_PROVIDER, ROOM, UUID.randomUUID()).status()).isEqualTo(ImageResultStatus.NOT_FOUND);
    }

    @Test
    void reorderMustListEveryImageExactlyOnce() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        when(imageRepository.findByRoom(ROOM)).thenReturn(List.of(view(a, ROOM, 1), view(b, ROOM, 2)));

        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(a), 4)).status()).isEqualTo(ImageResultStatus.INVALID);
        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(a, a), 4)).status()).isEqualTo(ImageResultStatus.INVALID);
        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(a, UUID.randomUUID()), 4)).status()).isEqualTo(ImageResultStatus.INVALID);
        verify(imageRepository, never()).updatePosition(any(), anyInt());

        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(b, a), 4)).status()).isEqualTo(ImageResultStatus.SUCCESS);
        verify(imageRepository).updatePosition(b, 1);
        verify(imageRepository).updatePosition(a, 2);
    }

    @Test
    void reorderNeedsTheRoomVersionLastRead() {
        UUID a = UUID.randomUUID();
        when(imageRepository.findByRoom(ROOM)).thenReturn(List.of(view(a, ROOM, 1)));

        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(a), null)).status()).isEqualTo(ImageResultStatus.INVALID);
        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(a), 3)).status()).isEqualTo(ImageResultStatus.STATE_CONFLICT);
        verify(imageRepository, never()).updatePosition(any(), anyInt());
        verify(roomExternalApi, never()).raiseVersion(any());
    }

    @Test
    void clientsCountPositionsFromZero() {
        when(imageRepository.findByRoom(ROOM)).thenReturn(List.of(view(UUID.randomUUID(), ROOM, 1), view(UUID.randomUUID(), ROOM, 2)));

        assertThat(imageService.list(PROVIDER, ROOM).images().images()).extracting(ImageSummary::position).containsExactly(0, 1);
    }

    @Test
    void deleteRefusesAnImageOfAnotherRoomAndClosesGaps() {
        UUID otherRoomsImage = UUID.randomUUID();
        when(imageRepository.findById(otherRoomsImage)).thenReturn(Optional.of(view(otherRoomsImage, UUID.randomUUID(), 1)));
        assertThat(imageService.delete(PROVIDER, ROOM, otherRoomsImage).status()).isEqualTo(ImageResultStatus.NOT_FOUND);
        verify(imageRepository, never()).delete(any());
        verify(events, never()).publishEvent(any(Object.class));

        UUID first = UUID.randomUUID();
        UUID last = UUID.randomUUID();
        when(imageRepository.findByRoom(ROOM)).thenReturn(List.of(view(last, ROOM, 3)));   // after deleting the middle one
        assertThat(imageService.delete(PROVIDER, ROOM, first).status()).isEqualTo(ImageResultStatus.SUCCESS);
        verify(imageRepository).delete(first);
        verify(events).publishEvent(new ImageDeletedEvent(ROOM + "/" + first));   // its files go after the commit
        verify(imageStorage, never()).delete(any());
        verify(imageRepository).updatePosition(last, 1);
    }

    @Test
    void imagesChangeOnlyOnAnActiveRoomButCanBeListedOnAnyOwnedRoom() {
        assertThat(imageService.upload(PROVIDER, DRAFT_ROOM, PNG).status()).isEqualTo(ImageResultStatus.STATE_CONFLICT);
        assertThat(imageService.reorder(PROVIDER, DRAFT_ROOM, new ImageOrderForm(List.of(), 1)).status()).isEqualTo(ImageResultStatus.STATE_CONFLICT);
        assertThat(imageService.delete(PROVIDER, DRAFT_ROOM, UUID.randomUUID()).status()).isEqualTo(ImageResultStatus.STATE_CONFLICT);
        assertThat(imageService.list(PROVIDER, DRAFT_ROOM).status()).isEqualTo(ImageResultStatus.SUCCESS);
        verify(imageRepository, never()).insert(any(), any(), any(), any(), anyInt());
    }
}
