package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import shrinejar.roomscanner_catalogueservice.shared.event.RoomClosedMessage;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomSellableMessage;

class RoomLifecycleServiceTest {

    private RoomRepository roomRepository;
    private RoomLifecycleService lifecycle;

    @BeforeEach
    void setUp() {
        roomRepository = mock(RoomRepository.class);
        lifecycle = new RoomLifecycleService(roomRepository);
    }

    @Test
    void acceptedActivatesADraftRoomAndARepeatChangesNothing() {
        UUID roomId = UUID.randomUUID();
        when(roomRepository.activate(roomId)).thenReturn(true, false);

        assertThat(lifecycle.onRoomSellable(new RoomSellableMessage(roomId, true, null))).isTrue();
        assertThat(lifecycle.onRoomSellable(new RoomSellableMessage(roomId, true, null))).isFalse();
        verify(roomRepository, never()).refuse(any(), any());
    }

    @Test
    void refusedKeepsTheRoomDraftWithBookingsReason() {
        UUID roomId = UUID.randomUUID();
        when(roomRepository.refuse(roomId, "Price below minimum")).thenReturn(true);

        assertThat(lifecycle.onRoomSellable(new RoomSellableMessage(roomId, false, "Price below minimum"))).isTrue();
        verify(roomRepository, never()).activate(any());
    }

    @Test
    void closedArchivesOnlyForTheOpenRequest() {
        UUID roomId = UUID.randomUUID();
        UUID open = UUID.randomUUID();
        UUID stale = UUID.randomUUID();
        OffsetDateTime closedAt = OffsetDateTime.now();
        when(roomRepository.archive(roomId, open, closedAt)).thenReturn(Optional.of(closedAt));
        when(roomRepository.archive(eq(roomId), eq(stale), any())).thenReturn(Optional.empty());

        assertThat(lifecycle.onRoomClosed(new RoomClosedMessage(roomId, open, closedAt))).isTrue();
        assertThat(lifecycle.onRoomClosed(new RoomClosedMessage(roomId, stale, closedAt))).isFalse();
    }

    @Test
    void incompleteMessagesAreIgnored() {
        assertThat(lifecycle.onRoomSellable(null)).isFalse();
        assertThat(lifecycle.onRoomClosed(new RoomClosedMessage(UUID.randomUUID(), null, null))).isFalse();
        verify(roomRepository, never()).archive(any(), any(), any());
    }
}
