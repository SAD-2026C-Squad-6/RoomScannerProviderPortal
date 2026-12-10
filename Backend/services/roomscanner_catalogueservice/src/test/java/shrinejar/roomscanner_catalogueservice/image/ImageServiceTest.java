package shrinejar.roomscanner_catalogueservice.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageOrderForm;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResultStatus;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageView;
import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;

class ImageServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final UUID OTHER_PROVIDER = UUID.randomUUID();
    private static final UUID ROOM = UUID.randomUUID();
    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3 };
    private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2 };
    private static final byte[] GIF = { 'G', 'I', 'F', '8', '9', 'a', 1, 2 };

    private ImageRepository imageRepository;
    private ImageService imageService;

    @BeforeEach
    void setUp() {
        imageRepository = mock(ImageRepository.class);
        RoomExternalApi roomExternalApi = mock(RoomExternalApi.class);
        when(roomExternalApi.isOwnedBy(ROOM, PROVIDER)).thenReturn(true);
        when(roomExternalApi.isOwnedBy(ROOM, OTHER_PROVIDER)).thenReturn(false);
        imageService = new ImageService(imageRepository, roomExternalApi, 20, 3);   // tiny limits for the tests

        when(imageRepository.findMeta(any())).thenAnswer(inv -> Optional.of(view(inv.getArgument(0), ROOM, 0)));
    }

    private static ImageView view(UUID imageId, UUID roomId, int position) {
        return new ImageView(imageId, roomId, "/images/" + imageId, ImageTypes.PNG, position, 11);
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
        verify(imageRepository).lockRoomImages(ROOM);
        verify(imageRepository).insert(any(), eq(ROOM), eq(JPEG), eq(ImageTypes.JPEG), eq(2));
    }

    @Test
    void rejectsUnsupportedEmptyAndOversizedFiles() {
        assertThat(imageService.upload(PROVIDER, ROOM, GIF).errors().get("file").code()).isEqualTo("UNSUPPORTED_TYPE");
        assertThat(imageService.upload(PROVIDER, ROOM, new byte[0]).errors().get("file").code()).isEqualTo("REQUIRED");
        assertThat(imageService.upload(PROVIDER, ROOM, null).errors().get("file").code()).isEqualTo("REQUIRED");

        byte[] big = new byte[21];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        assertThat(imageService.upload(PROVIDER, ROOM, big).errors().get("file").code()).isEqualTo("TOO_LARGE");

        verify(imageRepository, never()).insert(any(), any(), any(), any(), anyInt());
    }

    @Test
    void rejectsUploadOverThePerRoomLimit() {
        when(imageRepository.countByRoom(ROOM)).thenReturn(3);

        ImageResult result = imageService.upload(PROVIDER, ROOM, PNG);

        assertThat(result.status()).isEqualTo(ImageResultStatus.INVALID);
        assertThat(result.errors().get("file").code()).isEqualTo("TOO_MANY_IMAGES");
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
        when(imageRepository.findByRoom(ROOM)).thenReturn(List.of(view(a, ROOM, 0), view(b, ROOM, 1)));

        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(a))).status()).isEqualTo(ImageResultStatus.INVALID);
        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(a, a))).status()).isEqualTo(ImageResultStatus.INVALID);
        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(a, UUID.randomUUID()))).status()).isEqualTo(ImageResultStatus.INVALID);
        verify(imageRepository, never()).updatePosition(any(), anyInt());

        assertThat(imageService.reorder(PROVIDER, ROOM, new ImageOrderForm(List.of(b, a))).status()).isEqualTo(ImageResultStatus.SUCCESS);
        verify(imageRepository).updatePosition(b, 0);
        verify(imageRepository).updatePosition(a, 1);
    }

    @Test
    void deleteRefusesAnImageOfAnotherRoomAndClosesGaps() {
        UUID otherRoomsImage = UUID.randomUUID();
        when(imageRepository.findMeta(otherRoomsImage)).thenReturn(Optional.of(view(otherRoomsImage, UUID.randomUUID(), 0)));
        assertThat(imageService.delete(PROVIDER, ROOM, otherRoomsImage).status()).isEqualTo(ImageResultStatus.NOT_FOUND);
        verify(imageRepository, never()).delete(any());

        UUID first = UUID.randomUUID();
        UUID last = UUID.randomUUID();
        when(imageRepository.findByRoom(ROOM)).thenReturn(List.of(view(last, ROOM, 2)));   // after deleting the middle one
        assertThat(imageService.delete(PROVIDER, ROOM, first).status()).isEqualTo(ImageResultStatus.SUCCESS);
        verify(imageRepository).delete(first);
        verify(imageRepository).updatePosition(last, 0);
    }
}
