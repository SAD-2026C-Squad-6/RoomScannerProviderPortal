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
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.SellableSnapshot;
import shrinejar.roomscanner_catalogueservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomDetail;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm.Money;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm.SellableForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomPatchForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResultStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.dto.BranchLocation;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomArchiveRequestedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomCreatedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

class RoomServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final UUID OTHER_PROVIDER = UUID.randomUUID();
    private static final UUID BRANCH = UUID.randomUUID();
    private static final BranchLocation DA_NANG = new BranchLocation(BRANCH, "VN-DAD", "Asia/Ho_Chi_Minh");

    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-11T03:15:00Z");

    private RoomRepository roomRepository;
    private BranchExternalApi branchExternalApi;
    private OutboxExternalApi outboxExternalApi;
    private ReadModelExternalApi readModelExternalApi;
    private RoomService roomService;

    @BeforeEach
    void setUp() {
        roomRepository = mock(RoomRepository.class);
        branchExternalApi = mock(BranchExternalApi.class);
        outboxExternalApi = mock(OutboxExternalApi.class);
        readModelExternalApi = mock(ReadModelExternalApi.class);
        ImageExternalApi imageExternalApi = mock(ImageExternalApi.class);
        when(imageExternalApi.summariesFor(anyCollection())).thenReturn(Map.of());
        when(roomRepository.findAmenities(anyCollection())).thenReturn(Map.of());
        // A real recorder over a mock outbox, so the tests see the events it writes
        roomService = new RoomService(roomRepository, branchExternalApi, imageExternalApi, readModelExternalApi,
            new RoomEventRecorder(outboxExternalApi));

        when(branchExternalApi.lockOwnedBranch(BRANCH, PROVIDER)).thenReturn(Optional.of(DA_NANG));
        when(branchExternalApi.lockOwnedBranch(BRANCH, OTHER_PROVIDER)).thenReturn(Optional.empty());
    }

    private static RoomForm validForm() {
        return new RoomForm(" Deluxe Double ", "double", 2, List.of("free_wifi", "KITCHEN", "FREE_WIFI"),
            new SellableForm(new Money(12_000L, "usd"), 5, null));
    }

    private static RoomModel room(UUID roomId, RoomStatus status, int version) {
        return new RoomModel(roomId, BRANCH, PROVIDER, "Deluxe", "DOUBLE", 2, status, null,
            status == RoomStatus.ARCHIVE_PENDING ? UUID.randomUUID() : null, 0, version,
            ProviderType.HOTEL, CREATED_AT, CREATED_AT);
    }

    private void stored(RoomModel room) {
        when(roomRepository.findById(room.roomId())).thenReturn(Optional.of(room));
        when(roomRepository.lockById(room.roomId())).thenReturn(Optional.of(room));
    }

    private void noRoomIsInserted() {
        verify(roomRepository, never()).insert(any(), any(), any(), any(), any(), anyInt());
    }

    // ---------- C3 ----------

    @Test
    void createsDraftRoomAndPassesPriceAndQuantityOnInRoomCreated() {
        ArgumentCaptor<UUID> roomId = ArgumentCaptor.forClass(UUID.class);
        when(roomRepository.findById(any())).thenAnswer(inv -> Optional.of(room(inv.getArgument(0), RoomStatus.DRAFT, 1)));

        RoomResult result = roomService.createRoom(PROVIDER, BRANCH, validForm());

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        assertThat(result.room().status()).isEqualTo(RoomStatus.DRAFT);
        verify(roomRepository).insert(roomId.capture(), eq(BRANCH), eq(PROVIDER), eq("Deluxe Double"), eq("DOUBLE"), eq(2));
        verify(roomRepository).replaceAmenities(roomId.getValue(), List.of("FREE_WIFI", "KITCHEN"));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outboxExternalApi).record(eq(Topics.ROOM_EVENTS), eq(roomId.getValue().toString()), event.capture());
        RoomCreatedEvent created = (RoomCreatedEvent) event.getValue();
        assertThat(created.type()).isEqualTo("room.created");
        assertThat(created.branchId()).isEqualTo(BRANCH);
        assertThat(created.cityId()).isEqualTo("VN-DAD");
        assertThat(created.timeZone()).isEqualTo("Asia/Ho_Chi_Minh");
        assertThat(created.nightlyPrice()).isEqualTo(12_000L);
        assertThat(created.currency()).isEqualTo("USD");
        assertThat(created.startingQuantity()).isEqualTo(5);
    }

    @Test
    void rejectsInvalidFieldsWithoutSavingOrPublishing() {
        RoomForm bad = new RoomForm("", "KING", 0, List.of("SWIMMING_POOL"), new SellableForm(new Money(-1L, "VND"), 0, null));

        RoomResult result = roomService.createRoom(PROVIDER, BRANCH, bad);

        assertThat(result.status()).isEqualTo(RoomResultStatus.INVALID_FORM);
        assertThat(result.errors()).containsOnlyKeys("name", "roomType", "capacity", "amenities",
            "sellable.nightlyRate.amount", "sellable.nightlyRate.currency", "sellable.baseQuantity");
        assertThat(roomService.createRoom(PROVIDER, BRANCH, new RoomForm("R", "DOUBLE", 2, null, null)).errors())
            .containsOnlyKeys("amenities", "sellable");
        assertThat(roomService.createRoom(PROVIDER, BRANCH, new RoomForm("R", "DOUBLE", 2, List.of(), new SellableForm(null, null, null))).errors())
            .containsOnlyKeys("sellable.nightlyRate.amount", "sellable.nightlyRate.currency", "sellable.baseQuantity");
        noRoomIsInserted();
        verify(outboxExternalApi, never()).record(anyString(), anyString(), any());
    }

    @Test
    void anotherProvidersBranchIsNotFound() {
        assertThat(roomService.createRoom(OTHER_PROVIDER, BRANCH, validForm()).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        noRoomIsInserted();
    }

    // ---------- C4, C6 ----------

    @Test
    void patchKeepsMissingFieldsAndNeedsTheCurrentVersion() {
        UUID roomId = UUID.randomUUID();
        stored(room(roomId, RoomStatus.ACTIVE, 4));

        assertThat(roomService.patchRoom(PROVIDER, roomId, new RoomPatchForm(3, "New", null, null, null)).status())
            .isEqualTo(RoomResultStatus.STATE_CONFLICT);
        assertThat(roomService.patchRoom(PROVIDER, roomId, new RoomPatchForm(null, "New", null, null, null)).status())
            .isEqualTo(RoomResultStatus.INVALID_FORM);
        verify(roomRepository, never()).updateContent(any(), any(), any(), anyInt());

        assertThat(roomService.patchRoom(PROVIDER, roomId, new RoomPatchForm(4, " New name ", null, null, null)).status())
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

        assertThat(roomService.patchRoom(PROVIDER, draft, new RoomPatchForm(1, "N", null, null, null)).status())
            .isEqualTo(RoomResultStatus.STATE_CONFLICT);
        assertThat(roomService.patchRoom(PROVIDER, pending, amenities(2, List.of())).status())
            .isEqualTo(RoomResultStatus.STATE_CONFLICT);
        assertThat(roomService.patchRoom(OTHER_PROVIDER, draft, new RoomPatchForm(1, "N", null, null, null)).status())
            .isEqualTo(RoomResultStatus.NOT_FOUND);
        assertThat(roomService.getRoom(OTHER_PROVIDER, draft).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
    }

    @Test
    void patchReplacesTheWholeAmenitySetAndRaisesTheVersionOnce() {
        UUID roomId = UUID.randomUUID();
        stored(room(roomId, RoomStatus.ACTIVE, 1));

        assertThat(roomService.patchRoom(PROVIDER, roomId, amenities(1, List.of("kitchen", "pets_allowed"))).status())
            .isEqualTo(RoomResultStatus.SUCCESS);
        verify(roomRepository).replaceAmenities(roomId, List.of("KITCHEN", "PETS_ALLOWED"));
        verify(roomRepository).raiseVersion(roomId);

        // Together with another field, saving that field already raises the version
        roomService.patchRoom(PROVIDER, roomId, new RoomPatchForm(1, "New", null, null, List.of("KITCHEN")));
        verify(roomRepository).updateContent(roomId, "New", "DOUBLE", 2);
        verify(roomRepository).raiseVersion(roomId);   // still only the first time
    }

    @Test
    void patchRefusesAnUnknownAmenityAndARequestThatChangesNothing() {
        UUID roomId = UUID.randomUUID();
        stored(room(roomId, RoomStatus.ACTIVE, 1));

        assertThat(roomService.patchRoom(PROVIDER, roomId, amenities(1, List.of("POOL"))).errors()).containsOnlyKeys("amenities");
        assertThat(roomService.patchRoom(PROVIDER, roomId, amenities(1, null)).errors()).containsOnlyKeys("request");
        verify(roomRepository, never()).replaceAmenities(any(), anyCollection());
    }

    @Test
    void sendingTheSameAmenitySetAgainChangesNothing() {
        UUID roomId = UUID.randomUUID();
        stored(room(roomId, RoomStatus.ACTIVE, 3));
        when(roomRepository.findAmenities(anyCollection())).thenReturn(Map.of(roomId, List.of("FREE_WIFI", "KITCHEN")));

        RoomResult result = roomService.patchRoom(PROVIDER, roomId, amenities(3, List.of("kitchen", "FREE_WIFI", "KITCHEN")));

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        assertThat(result.room().version()).isEqualTo(3);
        assertThat(result.room().amenities()).containsExactlyInAnyOrder("FREE_WIFI", "KITCHEN");
        verify(roomRepository, never()).replaceAmenities(any(), anyCollection());
        verify(roomRepository, never()).raiseVersion(any());
    }

    private static RoomPatchForm amenities(int version, List<String> amenities) {
        return new RoomPatchForm(version, null, null, null, amenities);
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
    void archivingAgainReturnsTheCurrentStateWithoutAskingBookingTwice() {
        UUID pending = UUID.randomUUID();
        stored(room(pending, RoomStatus.ARCHIVE_PENDING, 2));

        RoomResult result = roomService.requestArchive(PROVIDER, pending);

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        assertThat(result.room().status()).isEqualTo(RoomStatus.ARCHIVE_PENDING);
        nothingIsAskedOfBooking();
    }

    @Test
    void aDraftOrAnotherProvidersRoomCannotBeArchived() {
        UUID draft = UUID.randomUUID();
        stored(room(draft, RoomStatus.DRAFT, 1));

        assertThat(roomService.requestArchive(PROVIDER, draft).status()).isEqualTo(RoomResultStatus.STATE_CONFLICT);
        assertThat(roomService.requestArchive(OTHER_PROVIDER, draft).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        nothingIsAskedOfBooking();
    }

    private void nothingIsAskedOfBooking() {
        verify(roomRepository, never()).requestArchive(any(), any());
        verify(outboxExternalApi, never()).record(anyString(), anyString(), any());
    }

    // ---------- C8 room details with the read model ----------

    private static final SellableSnapshot FIFTY_DOLLARS = new SellableSnapshot(
        new shrinejar.roomscanner_catalogueservice.readmodel.dto.Money(5000, "USD"), 3, null, CREATED_AT);

    @Test
    void anActiveRoomsDetailsShowWhatItSellsFor() {
        UUID active = UUID.randomUUID();
        stored(room(active, RoomStatus.ACTIVE, 2));
        when(readModelExternalApi.read(List.of(active), null)).thenReturn(Map.of(active, new RoomOffer(FIFTY_DOLLARS, null)));

        RoomDetail detail = roomService.getRoomDetail(PROVIDER, active).orElseThrow();

        assertThat(detail.sellable()).isEqualTo(FIFTY_DOLLARS);
        assertThat(detail.sellableStatus()).isNull();
    }

    @Test
    void anActiveRoomTheReadModelCannotAnswerForIsShownUnavailable() {
        UUID active = UUID.randomUUID();
        stored(room(active, RoomStatus.ACTIVE, 2));
        when(readModelExternalApi.read(List.of(active), null)).thenReturn(Map.of(active, RoomOffer.CHECK_AVAILABILITY));

        RoomDetail detail = roomService.getRoomDetail(PROVIDER, active).orElseThrow();

        assertThat(detail.sellable()).isNull();
        assertThat(detail.sellableStatus()).isEqualTo("UNAVAILABLE");
    }

    @Test
    void aRoomNotOnSaleIsNotLookedUpInTheReadModel() {
        UUID draft = UUID.randomUUID();
        UUID closing = UUID.randomUUID();
        stored(room(draft, RoomStatus.DRAFT, 1));
        stored(room(closing, RoomStatus.ARCHIVE_PENDING, 3));

        assertThat(roomService.getRoomDetail(PROVIDER, draft).orElseThrow().sellableStatus()).isEqualTo("UNAVAILABLE");
        assertThat(roomService.getRoomDetail(PROVIDER, closing).orElseThrow().sellableStatus()).isEqualTo("UNAVAILABLE");
        assertThat(roomService.getRoomDetail(OTHER_PROVIDER, draft)).isEmpty();
        verify(readModelExternalApi, never()).read(any(), any());
    }
}
