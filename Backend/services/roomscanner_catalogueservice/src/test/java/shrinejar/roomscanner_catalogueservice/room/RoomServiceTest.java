package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import shrinejar.roomscanner_catalogueservice.branch.BranchExternalApi;
import shrinejar.roomscanner_catalogueservice.image.ImageExternalApi;
import shrinejar.roomscanner_catalogueservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_catalogueservice.room.dto.PriceStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomAmenitiesForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomPatchForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResultStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.dto.BranchLocation;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomArchiveRequestedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomCreatedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

class RoomServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final UUID OTHER_PROVIDER = UUID.randomUUID();
    private static final UUID BRANCH = UUID.randomUUID();
    private static final BranchLocation DA_NANG = new BranchLocation(BRANCH, "VN-DAD", "Asia/Ho_Chi_Minh");

    private RoomRepository roomRepository;
    private BranchExternalApi branchExternalApi;
    private OutboxExternalApi outboxExternalApi;
    private RoomService roomService;

    @BeforeEach
    void setUp() {
        roomRepository = mock(RoomRepository.class);
        branchExternalApi = mock(BranchExternalApi.class);
        outboxExternalApi = mock(OutboxExternalApi.class);
        ImageExternalApi imageExternalApi = mock(ImageExternalApi.class);
        when(imageExternalApi.summariesFor(anyCollection())).thenReturn(Map.of());
        when(roomRepository.findAmenities(anyCollection())).thenReturn(Map.of());
        // A real recorder over a mock outbox, so the tests see the events it writes
        roomService = new RoomService(roomRepository, branchExternalApi, imageExternalApi, new RoomEventRecorder(outboxExternalApi));

        when(branchExternalApi.lockOwnedBranch(BRANCH, PROVIDER)).thenReturn(Optional.of(DA_NANG));
        when(branchExternalApi.lockOwnedBranch(BRANCH, OTHER_PROVIDER)).thenReturn(Optional.empty());
    }

    private static RoomForm validForm() {
        return new RoomForm(BRANCH, " Deluxe Double ", "double", 2, List.of("free_wifi", "AIR_CONDITIONING", "FREE_WIFI"),
            12_000L, "usd", 5, null);
    }

    private static RoomModel room(UUID roomId, RoomStatus status, int version) {
        return new RoomModel(roomId, BRANCH, PROVIDER, "Deluxe", "DOUBLE", 2, status, null,
            status == RoomStatus.ARCHIVE_PENDING ? UUID.randomUUID() : null, 0, version);
    }

    private void stored(RoomModel room) {
        when(roomRepository.findById(room.roomId())).thenReturn(Optional.of(room));
        when(roomRepository.lockById(room.roomId())).thenReturn(Optional.of(room));
    }

    // ---------- C3 ----------

    @Test
    void createsDraftRoomAndPassesPriceAndQuantityOnInRoomCreated() {
        ArgumentCaptor<RoomModel> inserted = ArgumentCaptor.forClass(RoomModel.class);
        when(roomRepository.findById(any())).thenAnswer(inv -> Optional.of(room(inv.getArgument(0), RoomStatus.DRAFT, 1)));

        RoomResult result = roomService.createRoom(PROVIDER, validForm());

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        assertThat(result.room().status()).isEqualTo(RoomStatus.DRAFT);
        verify(roomRepository).insert(inserted.capture());
        assertThat(inserted.getValue().name()).isEqualTo("Deluxe Double");
        assertThat(inserted.getValue().roomType()).isEqualTo("DOUBLE");
        verify(roomRepository).replaceAmenities(inserted.getValue().roomId(), List.of("FREE_WIFI", "AIR_CONDITIONING"));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outboxExternalApi).record(eq(Topics.ROOM_EVENTS), eq(inserted.getValue().roomId().toString()), event.capture());
        RoomCreatedEvent created = (RoomCreatedEvent) event.getValue();
        assertThat(created.type()).isEqualTo("room.created");
        assertThat(created.cityId()).isEqualTo("VN-DAD");
        assertThat(created.timeZone()).isEqualTo("Asia/Ho_Chi_Minh");
        assertThat(created.nightlyPrice()).isEqualTo(12_000L);
        assertThat(created.currency()).isEqualTo("USD");
        assertThat(created.startingQuantity()).isEqualTo(5);
    }

    @Test
    void rejectsInvalidFieldsWithoutSavingOrPublishing() {
        RoomForm bad = new RoomForm(BRANCH, "", "KING", 0, List.of("SWIMMING_POOL"), -1L, "VND", 5000, null);

        RoomResult result = roomService.createRoom(PROVIDER, bad);

        assertThat(result.status()).isEqualTo(RoomResultStatus.INVALID_FORM);
        assertThat(result.errors()).containsOnlyKeys(
            "name", "roomType", "capacity", "amenities", "nightlyPrice", "currency", "startingQuantity");
        verify(roomRepository, never()).insert(any());
        verify(outboxExternalApi, never()).record(anyString(), anyString(), any());
    }

    @Test
    void anotherProvidersBranchIsNotFoundAndAMissingBranchIdIsInvalid() {
        assertThat(roomService.createRoom(OTHER_PROVIDER, validForm()).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        RoomForm noBranch = new RoomForm(null, "R", "DOUBLE", 2, null, 1L, "USD", 1, null);
        assertThat(roomService.createRoom(PROVIDER, noBranch).errors()).containsOnlyKeys("branchId");
        verify(roomRepository, never()).insert(any());
    }

    // ---------- C4, C6 ----------

    @Test
    void patchKeepsMissingFieldsAndNeedsTheCurrentVersion() {
        UUID roomId = UUID.randomUUID();
        stored(room(roomId, RoomStatus.ACTIVE, 4));

        assertThat(roomService.patchRoom(PROVIDER, roomId, new RoomPatchForm(3, "New", null, null)).status())
            .isEqualTo(RoomResultStatus.STATE_CONFLICT);
        assertThat(roomService.patchRoom(PROVIDER, roomId, new RoomPatchForm(null, "New", null, null)).status())
            .isEqualTo(RoomResultStatus.INVALID_FORM);
        verify(roomRepository, never()).updateContent(any(), any(), any(), anyInt());

        assertThat(roomService.patchRoom(PROVIDER, roomId, new RoomPatchForm(4, " New name ", null, null)).status())
            .isEqualTo(RoomResultStatus.SUCCESS);
        verify(roomRepository).updateContent(roomId, "New name", "DOUBLE", 2);
        verify(outboxExternalApi, never()).record(anyString(), anyString(), any());   // Booking holds no content
    }

    @Test
    void draftOrPendingRoomsCannotBeEditedAndOtherProvidersRoomsAreMissing() {
        UUID draft = UUID.randomUUID();
        UUID pending = UUID.randomUUID();
        stored(room(draft, RoomStatus.DRAFT, 1));
        stored(room(pending, RoomStatus.ARCHIVE_PENDING, 2));

        assertThat(roomService.patchRoom(PROVIDER, draft, new RoomPatchForm(1, "N", null, null)).status())
            .isEqualTo(RoomResultStatus.STATE_CONFLICT);
        assertThat(roomService.replaceAmenities(PROVIDER, pending, new RoomAmenitiesForm(2, List.of())).status())
            .isEqualTo(RoomResultStatus.STATE_CONFLICT);
        assertThat(roomService.patchRoom(OTHER_PROVIDER, draft, new RoomPatchForm(1, "N", null, null)).status())
            .isEqualTo(RoomResultStatus.NOT_FOUND);
        assertThat(roomService.getRoom(OTHER_PROVIDER, draft).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
    }

    @Test
    void replacesTheWholeAmenitySetAndRaisesTheVersion() {
        UUID roomId = UUID.randomUUID();
        stored(room(roomId, RoomStatus.ACTIVE, 1));

        assertThat(roomService.replaceAmenities(PROVIDER, roomId, new RoomAmenitiesForm(1, List.of("kitchen", "pets_allowed"))).status())
            .isEqualTo(RoomResultStatus.SUCCESS);
        verify(roomRepository).replaceAmenities(roomId, List.of("KITCHEN", "PETS_ALLOWED"));
        verify(roomRepository).bumpVersion(roomId);

        assertThat(roomService.replaceAmenities(PROVIDER, roomId, new RoomAmenitiesForm(1, List.of("POOL"))).errors())
            .containsKey("amenities");
        assertThat(roomService.replaceAmenities(PROVIDER, roomId, new RoomAmenitiesForm(1, null)).errors())
            .containsKey("amenities");
    }

    @Test
    void sendingTheSameAmenitySetAgainChangesNothing() {
        UUID roomId = UUID.randomUUID();
        stored(room(roomId, RoomStatus.ACTIVE, 3));
        when(roomRepository.findAmenities(anyCollection())).thenReturn(Map.of(roomId, List.of("FREE_WIFI", "KITCHEN")));

        RoomResult result = roomService.replaceAmenities(PROVIDER, roomId, new RoomAmenitiesForm(3, List.of("kitchen", "FREE_WIFI", "KITCHEN")));

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        assertThat(result.room().version()).isEqualTo(3);
        assertThat(result.room().amenities()).containsExactlyInAnyOrder("FREE_WIFI", "KITCHEN");
        verify(roomRepository, never()).replaceAmenities(any(), anyCollection());
        verify(roomRepository, never()).bumpVersion(any());
    }

    // ---------- C8 ----------

    @Test
    void priceShowsAsBeingSetUpForADraftRoomAndUnavailableAfterwards() {
        UUID draft = UUID.randomUUID();
        UUID active = UUID.randomUUID();
        when(branchExternalApi.isOwnedBy(BRANCH, PROVIDER)).thenReturn(true);
        when(roomRepository.findByBranch(BRANCH)).thenReturn(List.of(
            room(draft, RoomStatus.DRAFT, 1), room(active, RoomStatus.ACTIVE, 2), room(UUID.randomUUID(), RoomStatus.ARCHIVE_PENDING, 3)));

        assertThat(roomService.listRooms(PROVIDER, BRANCH).orElseThrow()).extracting(RoomView::priceStatus)
            .containsExactly(PriceStatus.BEING_SET_UP, PriceStatus.UNAVAILABLE, PriceStatus.UNAVAILABLE);
        assertThat(roomService.listRooms(OTHER_PROVIDER, BRANCH)).isEmpty();
    }

    @Test
    void anArchivedRoomOpensReadOnlyByItsIdWithoutAPrice() {
        UUID roomId = UUID.randomUUID();
        OffsetDateTime archivedAt = OffsetDateTime.now();
        when(roomRepository.findById(roomId)).thenReturn(Optional.empty());
        when(roomRepository.findArchived(roomId, PROVIDER)).thenReturn(Optional.of(new RoomView(
            roomId, BRANCH, "Old", "DOUBLE", 2, RoomStatus.ARCHIVED, null, 0, List.of(), List.of(), null, archivedAt)));

        RoomResult result = roomService.getRoom(PROVIDER, roomId);

        assertThat(result.room().status()).isEqualTo(RoomStatus.ARCHIVED);
        assertThat(result.room().priceStatus()).isNull();
        assertThat(result.room().archivedAt()).isEqualTo(archivedAt);
        assertThat(roomService.getRoom(OTHER_PROVIDER, roomId).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
    }

    // ---------- C7 ----------

    @Test
    void archiveMarksTheRoomPendingAndAsksBookingToCloseIt() {
        UUID roomId = UUID.randomUUID();
        stored(room(roomId, RoomStatus.ACTIVE, 1));

        assertThat(roomService.requestArchive(PROVIDER, roomId).status()).isEqualTo(RoomResultStatus.SUCCESS);

        ArgumentCaptor<UUID> requestId = ArgumentCaptor.forClass(UUID.class);
        verify(roomRepository).requestArchive(eq(roomId), requestId.capture());
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outboxExternalApi).record(eq(Topics.ROOM_EVENTS), eq(roomId.toString()), event.capture());
        RoomArchiveRequestedEvent requested = (RoomArchiveRequestedEvent) event.getValue();
        assertThat(requested.type()).isEqualTo("room.archive-requested");
        assertThat(requested.requestId()).isEqualTo(requestId.getValue());
    }

    @Test
    void onlyAnActiveRoomCanBeArchived() {
        UUID pending = UUID.randomUUID();
        stored(room(pending, RoomStatus.ARCHIVE_PENDING, 2));

        assertThat(roomService.requestArchive(PROVIDER, pending).status()).isEqualTo(RoomResultStatus.STATE_CONFLICT);
        assertThat(roomService.requestArchive(OTHER_PROVIDER, pending).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        verify(roomRepository, never()).requestArchive(any(), any());
        verify(outboxExternalApi, never()).record(anyString(), anyString(), any());
    }
}
