package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.room.model.PendingArchive;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionLog;

/** B5 archive re-request: which rooms are asked again, with what, and when a person is told. */
@ExtendWith(MockitoExtension.class)
class ArchiveResendServiceTest {

    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);
    private static final Duration ONE_HOUR = Duration.ofHours(1);

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private RoomEventRecorder roomEventRecorder;

    @Mock
    private AttentionLog attentionLog;

    private ArchiveResendService service;

    @BeforeEach
    void setUp() {
        service = new ArchiveResendService(roomRepository, roomEventRecorder, attentionLog, 3, FIVE_MINUTES, ONE_HOUR);
    }

    private static PendingArchive pending(int attempts) {
        return new PendingArchive(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
            OffsetDateTime.parse("2026-12-17T09:00:00Z"), attempts);
    }

    @Test
    void asksAgainWithTheSameRequestIdAndCountsTheAttempt() {
        PendingArchive room = pending(1);
        when(roomRepository.lockDueResends(3, FIVE_MINUTES, ONE_HOUR, ArchiveResendService.BATCH_SIZE)).thenReturn(List.of(room));

        assertThat(service.resendDueArchiveRequests()).isEqualTo(1);

        InOrder order = inOrder(roomEventRecorder, roomRepository);
        order.verify(roomEventRecorder).recordArchiveRequested(room.roomId(), room.providerId(), room.requestId());
        order.verify(roomRepository).markResent(room.roomId());
    }

    @Test
    void tellsAPersonOnceARoomHadEveryReRequest() {
        PendingArchive stuck = pending(3);
        when(roomRepository.markStuck(3, FIVE_MINUTES)).thenReturn(List.of(stuck));

        service.resendDueArchiveRequests();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, ?>> details = ArgumentCaptor.forClass(Map.class);
        verify(attentionLog).raise(eq(AttentionCode.ARCHIVE_STUCK), details.capture());
        Map<String, Object> raised = Map.copyOf(details.getValue());
        assertThat(raised).containsEntry("roomId", stuck.roomId())
            .containsEntry("requestId", stuck.requestId())
            .containsEntry("pendingSince", stuck.requestedAt())
            .containsEntry("attempts", 3);
    }

    @Test
    void doesNothingWhenNoRoomIsDue() {
        assertThat(service.resendDueArchiveRequests()).isZero();

        verify(roomEventRecorder, never()).recordArchiveRequested(any(), any(), any());
        verify(attentionLog, never()).raise(any(), any());
        verify(roomRepository, never()).markResent(any());
        verify(roomRepository).lockDueResends(anyInt(), any(), any(), anyInt());
    }
}
