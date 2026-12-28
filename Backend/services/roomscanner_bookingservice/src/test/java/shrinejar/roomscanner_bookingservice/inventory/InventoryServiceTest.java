package shrinejar.roomscanner_bookingservice.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    private static final short SHARD = 0;
    private static final UUID PROVIDER_ID = UUID.fromString("9daf4ec4-f022-5c60-857c-7075316d9512");   // on shard 0
    private static final UUID ROOM_ID = UUID.randomUUID();
    private static final UUID PACKAGE_ID = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 11);

    @Mock
    private NightRepository nightRepository;

    private InventoryService inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(nightRepository);
    }

    private static RoomModel room(RoomStatus status) {
        return new RoomModel(ROOM_ID, PROVIDER_ID, UUID.randomUUID(), "Australia/Sydney", 10_005, "USD", 3, PACKAGE_ID, status);
    }

    @Test
    void holdsRoomsOnlyWhenEnoughAreFreeEveryNight() {
        when(nightRepository.findMostHeld(SHARD, ROOM_ID, TODAY, TODAY.plusDays(2))).thenReturn(1);

        assertThat(inventoryService.hold(SHARD, room(RoomStatus.ON_SALE), TODAY, TODAY.plusDays(2), 3)).isFalse();
        verify(nightRepository, never()).hold(anyShort(), any(), any(), any(), anyInt());

        assertThat(inventoryService.hold(SHARD, room(RoomStatus.ON_SALE), TODAY, TODAY.plusDays(2), 2)).isTrue();
        verify(nightRepository).hold(SHARD, ROOM_ID, TODAY, TODAY.plusDays(2), 2);
    }
}
