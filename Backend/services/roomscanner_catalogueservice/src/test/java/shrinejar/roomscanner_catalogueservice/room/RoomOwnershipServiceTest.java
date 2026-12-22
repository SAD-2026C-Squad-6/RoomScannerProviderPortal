package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi.RoomAccess;
import shrinejar.roomscanner_catalogueservice.room.dto.ArchivedRoomView;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;

class RoomOwnershipServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final UUID OTHER_PROVIDER = UUID.randomUUID();
    private static final UUID BRANCH = UUID.randomUUID();
    private static final UUID ROOM = UUID.randomUUID();

    private RoomRepository roomRepository;
    private RoomOwnershipService roomOwnershipService;

    @BeforeEach
    void setUp() {
        roomRepository = mock(RoomRepository.class);
        when(roomRepository.findById(any())).thenReturn(Optional.empty());
        when(roomRepository.lockById(any())).thenReturn(Optional.empty());
        when(roomRepository.findArchived(any(), any())).thenReturn(Optional.empty());
        roomOwnershipService = new RoomOwnershipService(roomRepository);
    }

    private void storedWithStatus(RoomStatus status) {
        RoomModel room = new RoomModel(ROOM, BRANCH, PROVIDER, "Deluxe", "DOUBLE", 2, status, null, null, 0, 1,
            null, OffsetDateTime.now(), OffsetDateTime.now());
        when(roomRepository.findById(ROOM)).thenReturn(Optional.of(room));
        when(roomRepository.lockById(ROOM)).thenReturn(Optional.of(room));
    }

    @Test
    void onlyAnActiveRoomIsActiveAndAnotherProvidersRoomIsMissing() {
        storedWithStatus(RoomStatus.ACTIVE);
        assertThat(roomOwnershipService.accessFor(ROOM, PROVIDER)).isEqualTo(RoomAccess.ACTIVE);
        assertThat(roomOwnershipService.accessFor(ROOM, OTHER_PROVIDER)).isEqualTo(RoomAccess.MISSING);

        storedWithStatus(RoomStatus.DRAFT);
        assertThat(roomOwnershipService.accessFor(ROOM, PROVIDER)).isEqualTo(RoomAccess.NOT_ACTIVE);
    }

    @Test
    void lockForChangeLocksTheRowAndAnswersTheSame() {
        storedWithStatus(RoomStatus.ACTIVE);
        assertThat(roomOwnershipService.lockForChange(ROOM, PROVIDER)).isEqualTo(RoomAccess.ACTIVE);
        assertThat(roomOwnershipService.lockForChange(ROOM, OTHER_PROVIDER)).isEqualTo(RoomAccess.MISSING);
        verify(roomRepository, times(2)).lockById(ROOM);
        verify(roomRepository, never()).findById(any());
    }

    @Test
    void anArchivedRoomIsReadableOnlyToItsOwner() {
        when(roomRepository.findArchived(ROOM, PROVIDER)).thenReturn(Optional.of(new ArchivedRoomView(
            ROOM, BRANCH, "Old", "DOUBLE", 2, List.of(), OffsetDateTime.now())));

        assertThat(roomOwnershipService.accessFor(ROOM, PROVIDER)).isEqualTo(RoomAccess.NOT_ACTIVE);
        assertThat(roomOwnershipService.accessFor(ROOM, OTHER_PROVIDER)).isEqualTo(RoomAccess.MISSING);
        assertThat(roomOwnershipService.accessFor(UUID.randomUUID(), PROVIDER)).isEqualTo(RoomAccess.MISSING);
    }
}
