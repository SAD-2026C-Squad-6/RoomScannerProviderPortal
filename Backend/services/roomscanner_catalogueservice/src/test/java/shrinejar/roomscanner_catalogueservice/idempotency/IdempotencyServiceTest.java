package shrinejar.roomscanner_catalogueservice.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResultStatus;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;
import shrinejar.roomscanner_catalogueservice.image.dto.RoomImages;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyException;
import tools.jackson.databind.json.JsonMapper;

class IdempotencyServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final String KEY = "key-1";
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-11T03:15:00Z");
    private static final BranchForm FORM = new BranchForm("Saigon Central", "1 Le Loi", "VN-HCM", null);
    private static final BranchResult CREATED = BranchResult.success(
        new BranchView(UUID.randomUUID(), "Saigon Central", "1 Le Loi", "VN-HCM", "Ho Chi Minh City", "VN",
            "Asia/Ho_Chi_Minh", ProviderType.MOTEL_HOSTEL, 1, NOW, NOW, 0));

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final AtomicInteger creates = new AtomicInteger();
    private IdempotencyRepository repository;
    private IdempotencyService service;

    @BeforeEach
    void setUp() {
        repository = mock(IdempotencyRepository.class);
        service = new IdempotencyService(repository, jsonMapper);
    }

    private BranchResult create(String key, String operation, Object body, BranchResult result) {
        return service.once(new CreateRequest(PROVIDER, key, operation, body), BranchResult.class,
            created -> created.status() == BranchResultStatus.SUCCESS, () -> {
                creates.incrementAndGet();
                return result;
            });
    }

    private void keyIsFree() {
        when(repository.claim(any(), anyString(), anyString(), any(), any())).thenReturn(true);
    }

    // The hash the service computes for a request, read from what it tries to claim
    private String hashOf(String operation, Object body) {
        IdempotencyRepository other = mock(IdempotencyRepository.class);
        when(other.claim(any(), anyString(), anyString(), any(), any())).thenReturn(true);
        new IdempotencyService(other, jsonMapper).once(new CreateRequest(PROVIDER, KEY, operation, body), BranchResult.class, r -> true, () -> CREATED);
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(other).claim(eq(PROVIDER), eq(KEY), hash.capture(), any(), any());
        return hash.getValue();
    }

    @Test
    void withoutAKeyTheCreateSimplyRuns() {
        assertThat(create(null, "POST /branches", FORM, CREATED)).isSameAs(CREATED);
        assertThat(create(null, "POST /branches", FORM, CREATED)).isSameAs(CREATED);
        assertThat(creates).hasValue(2);
        verifyNoInteractions(repository);
    }

    @Test
    void firstUseCreatesAndSavesTheResultFor24Hours() {
        keyIsFree();

        assertThat(create(KEY, "POST /branches", FORM, CREATED)).isSameAs(CREATED);

        ArgumentCaptor<OffsetDateTime> now = ArgumentCaptor.forClass(OffsetDateTime.class);
        ArgumentCaptor<OffsetDateTime> expiresAt = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(repository).claim(eq(PROVIDER), eq(KEY), anyString(), now.capture(), expiresAt.capture());
        assertThat(expiresAt.getValue()).isEqualTo(now.getValue().plusHours(24));
        verify(repository).saveResponse(PROVIDER, KEY, jsonMapper.writeValueAsString(CREATED));
    }

    @Test
    void aRepeatReturnsTheFirstResultWithoutCreatingAgain() {
        StoredRequest first = new StoredRequest(hashOf("POST /branches", FORM), jsonMapper.writeValueAsString(CREATED));
        when(repository.find(PROVIDER, KEY)).thenReturn(first);

        assertThat(create(KEY, "POST /branches", FORM, null)).isEqualTo(CREATED);
        assertThat(creates).hasValue(0);
    }

    @Test
    void theSameKeyForAnotherRequestIsRefused() {
        StoredRequest first = new StoredRequest(hashOf("POST /branches", FORM), "{}");
        when(repository.find(PROVIDER, KEY)).thenReturn(first);
        BranchForm otherName = new BranchForm("Other", "1 Le Loi", "VN-HCM", null);

        assertThatThrownBy(() -> create(KEY, "POST /branches", otherName, CREATED))
            .isInstanceOfSatisfying(IdempotencyKeyException.class, ex -> assertThat(ex.code()).isEqualTo(ErrorCode.VERSION_CONFLICT));
        assertThatThrownBy(() -> create(KEY, "POST /rooms", FORM, CREATED)).isInstanceOf(IdempotencyKeyException.class);
        assertThat(creates).hasValue(0);
    }

    @Test
    void aCreateThatDoesNotSucceedReleasesTheKey() {
        keyIsFree();

        assertThat(create(KEY, "POST /branches", FORM, BranchResult.invalid(Map.of())).status()).isEqualTo(BranchResultStatus.INVALID_FORM);

        verify(repository).release(PROVIDER, KEY);
        verify(repository, never()).saveResponse(any(), any(), any());
    }

    @Test
    void blankAndOverlongKeysAreInvalid() {
        for (String bad : List.of("", "  ", "k".repeat(129))) {
            assertThatThrownBy(() -> create(bad, "POST /branches", FORM, CREATED))
                .isInstanceOfSatisfying(IdempotencyKeyException.class, ex -> assertThat(ex.code()).isEqualTo(ErrorCode.MALFORMED_REQUEST));
        }
        assertThat(creates).hasValue(0);
        verifyNoInteractions(repository);
    }

    @Test
    void uploadedFilesAreComparedByTheirBytes() {
        String first = hashOf("POST /rooms/1/images", new byte[] { 1, 2 });
        assertThat(hashOf("POST /rooms/1/images", new byte[] { 1, 2 })).isEqualTo(first);
        assertThat(hashOf("POST /rooms/1/images", new byte[] { 1, 3 })).isNotEqualTo(first);
        assertThat(hashOf("POST /rooms/2/images", new byte[] { 1, 2 })).isNotEqualTo(first);
        assertThat(hashOf("POST /rooms/1/images", null)).isNotEqualTo(first);   // no file sent
    }

    @Test
    void roomAndImageResultsSurviveBeingSaved() {
        UUID roomId = UUID.randomUUID();
        RoomResult room = RoomResult.success(new RoomView(roomId, UUID.randomUUID(), "Deluxe", "DOUBLE", 2,
            List.of("FREE_WIFI"), List.of(), RoomStatus.DRAFT, null, ProviderType.MOTEL_HOSTEL, 1, NOW, NOW));
        ImageResult image = ImageResult.success(new RoomImages(roomId,
            List.of(new ImageSummary(UUID.randomUUID(), "/thumb", "/full", "image/png", 0)), 2));

        assertThat(jsonMapper.readValue(jsonMapper.writeValueAsString(room), RoomResult.class)).isEqualTo(room);
        assertThat(jsonMapper.readValue(jsonMapper.writeValueAsString(image), ImageResult.class)).isEqualTo(image);
    }

    @Test
    void theDailyJobDeletesExpiredKeys() {
        new IdempotencyCleanupJob(repository).deleteExpiredKeys();
        verify(repository).deleteExpired(any());
    }
}
