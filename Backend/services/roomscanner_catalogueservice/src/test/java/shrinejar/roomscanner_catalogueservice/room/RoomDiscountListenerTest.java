package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import shrinejar.roomscanner_catalogueservice.discount.DiscountExternalApi;
import shrinejar.roomscanner_catalogueservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.event.DiscountPackageCancelled;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomChangedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

class RoomDiscountListenerTest {

    @Test
    void cancellingAPackageClearsItFromEveryRoomAndPublishesEach() {
        UUID provider = UUID.randomUUID();
        UUID packageId = UUID.randomUUID();
        UUID room1 = UUID.randomUUID();
        UUID room2 = UUID.randomUUID();

        RoomRepository roomRepository = mock(RoomRepository.class);
        OutboxExternalApi outbox = mock(OutboxExternalApi.class);
        DiscountExternalApi discounts = mock(DiscountExternalApi.class);
        when(roomRepository.findIdsByPackage(packageId)).thenReturn(List.of(room1, room2));
        when(roomRepository.findById(any())).thenAnswer(inv -> Optional.of(new RoomModel(inv.getArgument(0), UUID.randomUUID(),
            null, "Room", "DOUBLE_BED", 1L, "VND", 2, 1, "ACTIVE", OffsetDateTime.now())));
        when(roomRepository.findAmenities(anyCollection())).thenReturn(Map.of());

        new RoomDiscountListener(roomRepository, new RoomEventRecorder(outbox, discounts))
            .onPackageCancelled(new DiscountPackageCancelled(packageId, provider));

        verify(roomRepository).setPackage(room1, null);
        verify(roomRepository).setPackage(room2, null);
        ArgumentCaptor<Object> events = ArgumentCaptor.forClass(Object.class);
        verify(outbox, times(2)).record(eq(Topics.ROOM_CHANGED), any(), events.capture());
        assertThat(events.getAllValues()).allSatisfy(event -> {
            assertThat(((RoomChangedEvent) event).packageId()).isNull();
            assertThat(((RoomChangedEvent) event).providerId()).isEqualTo(provider);
        });
    }
}
