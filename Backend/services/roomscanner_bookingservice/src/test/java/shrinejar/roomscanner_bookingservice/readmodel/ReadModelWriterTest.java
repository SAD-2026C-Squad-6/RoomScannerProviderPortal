package shrinejar.roomscanner_bookingservice.readmodel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;

import shrinejar.roomscanner_bookingservice.readmodel.model.RoomSnapshot;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;

@ExtendWith(MockitoExtension.class)
class ReadModelWriterTest {

    private static final short SHARD_0 = 0;
    private static final short SHARD_1 = 1;
    private static final Instant NOW = Instant.parse("2027-02-01T03:00:00Z");   // still January in Honolulu
    private static final RoomSnapshot ROOM = new RoomSnapshot(
        UUID.randomUUID(), "Pacific/Honolulu", 5000, "USD", 2, RoomStatus.ON_SALE, 7, null, null, null);

    @Mock
    private ReadModelRepository readModelRepository;

    @Mock
    private ReadModelStore readModelStore;

    @Mock
    private PlatformTransactionManager transactionManager;

    private ReadModelWriter writer;

    @BeforeEach
    void setUp() {
        when(readModelRepository.getShardIds()).thenReturn(Set.of(SHARD_0, SHARD_1));
        lenient().when(readModelRepository.findUnpublished(anyShort(), anyInt())).thenReturn(List.of());
        writer = new ReadModelWriter(readModelRepository, readModelStore,
            Map.of(SHARD_0, transactionManager, SHARD_1, transactionManager), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void aRoomIsMarkedOnlyAfterRedisHasIt() {
        Map<LocalDate, Integer> held = Map.of(LocalDate.of(2027, 1, 31), 1);
        when(readModelRepository.findUnpublished(eq(SHARD_1), anyInt())).thenReturn(List.of(ROOM));
        // From 1 January: in Honolulu that is still this month
        when(readModelRepository.findHeld(SHARD_1, List.of(ROOM.roomId()), LocalDate.of(2027, 1, 1)))
            .thenReturn(Map.of(ROOM.roomId(), held));
        when(readModelStore.write(ROOM, held, NOW))
            .thenThrow(new DataAccessResourceFailureException("Redis is down")).thenReturn(OptionalLong.empty());

        writer.writeChanges();
        verify(readModelRepository, never()).markPublished(anyShort(), any(), any(Long.class));

        writer.writeChanges();
        verify(readModelRepository).markPublished(SHARD_1, ROOM.roomId(), 7);
    }

    @Test
    void aRoomThatRedisHasNewerIsNotMarked() {
        when(readModelRepository.findUnpublished(eq(SHARD_1), anyInt())).thenReturn(List.of(ROOM));
        when(readModelStore.write(ROOM, Map.of(), NOW)).thenReturn(OptionalLong.of(9));

        writer.writeChanges();

        verify(readModelRepository).raiseVersionAbove(SHARD_1, ROOM.roomId(), 9);
        verify(readModelRepository, never()).markPublished(anyShort(), any(), any(Long.class));
    }

    @Test
    void everyRoomIsWrittenAgainAtTheStartAndDailyButNotEveryTime() {
        writer.writeChanges();
        writer.writeChanges();
        verify(readModelRepository, times(1)).markAllUnpublished(SHARD_0);
        verify(readModelRepository, times(1)).markAllUnpublished(SHARD_1);

        writer.rewriteAll();
        writer.writeChanges();
        verify(readModelRepository, times(2)).markAllUnpublished(SHARD_0);
        verify(readModelRepository, times(2)).markAllUnpublished(SHARD_1);
    }

    @Test
    void aShardThatIsDownDoesNotStopTheOtherAndIsCaughtUpLater() {
        doThrow(new DataAccessResourceFailureException("shard down")).doNothing().when(readModelRepository).markAllUnpublished(SHARD_0);
        lenient().doNothing().when(readModelRepository).markAllUnpublished(SHARD_1);

        writer.writeChanges();
        verify(readModelRepository, never()).findUnpublished(eq(SHARD_0), anyInt());
        verify(readModelRepository).findUnpublished(eq(SHARD_1), anyInt());

        writer.writeChanges();
        verify(readModelRepository, times(2)).markAllUnpublished(SHARD_0);
        verify(readModelRepository).findUnpublished(eq(SHARD_0), anyInt());
    }
}
