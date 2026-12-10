package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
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
import shrinejar.roomscanner_catalogueservice.discount.DiscountExternalApi;
import shrinejar.roomscanner_catalogueservice.shared.dto.DiscountPackageSummary;
import shrinejar.roomscanner_catalogueservice.image.ImageExternalApi;
import shrinejar.roomscanner_catalogueservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResultStatus;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomArchivedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomChangedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

class RoomServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final UUID OTHER_PROVIDER = UUID.randomUUID();
    private static final UUID BRANCH = UUID.randomUUID();

    private RoomRepository roomRepository;
    private BranchExternalApi branchExternalApi;
    private OutboxExternalApi outboxExternalApi;
    private DiscountExternalApi discountExternalApi;
    private ActiveBookingChecker activeBookingChecker;
    private RoomService roomService;

    @BeforeEach
    void setUp() {
        roomRepository = mock(RoomRepository.class);
        branchExternalApi = mock(BranchExternalApi.class);
        outboxExternalApi = mock(OutboxExternalApi.class);
        discountExternalApi = mock(DiscountExternalApi.class);
        ImageExternalApi imageExternalApi = mock(ImageExternalApi.class);
        when(imageExternalApi.summariesFor(anyCollection())).thenReturn(Map.of());
        // A real recorder over mocks, so the tests still see the outbox events it writes
        RoomEventRecorder recorder = new RoomEventRecorder(outboxExternalApi, discountExternalApi);
        activeBookingChecker = mock(ActiveBookingChecker.class);
        roomService = new RoomService(roomRepository, branchExternalApi, imageExternalApi, discountExternalApi, recorder,
            activeBookingChecker);

        when(branchExternalApi.isOwnedBy(BRANCH, PROVIDER)).thenReturn(true);
        when(branchExternalApi.isOwnedBy(BRANCH, OTHER_PROVIDER)).thenReturn(false);
    }

    private static RoomForm validForm() {
        return new RoomForm(" Deluxe Double ", "double_bed", 1_500_000L, "vnd", 2, 5, null,
            List.of("free_wifi", "AIR_CONDITIONING", "FREE_WIFI"));
    }

    private void roomIsStoredAs(RoomModel room, List<String> amenities) {
        when(roomRepository.findById(room.roomId())).thenReturn(Optional.of(room));
        when(roomRepository.findAmenities(anyCollection())).thenReturn(Map.of(room.roomId(), amenities));
    }

    private static RoomModel storedRoom(UUID roomId) {
        return new RoomModel(roomId, BRANCH, null, "Deluxe Double", "DOUBLE_BED", 1_500_000L, "VND", 2, 5, "ACTIVE",
            OffsetDateTime.now());
    }

    @Test
    void createsRoomWithNormalizedFieldsAndRecordsRoomChangedEvent() {
        ArgumentCaptor<RoomModel> inserted = ArgumentCaptor.forClass(RoomModel.class);
        when(roomRepository.findById(any())).thenAnswer(inv -> Optional.of(storedRoom(inv.getArgument(0))));
        when(roomRepository.findAmenities(anyCollection())).thenReturn(Map.of());

        RoomResult result = roomService.createRoom(PROVIDER, BRANCH, validForm());

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        verify(roomRepository).insert(inserted.capture());
        assertThat(inserted.getValue().name()).isEqualTo("Deluxe Double");
        assertThat(inserted.getValue().roomType()).isEqualTo("DOUBLE_BED");
        assertThat(inserted.getValue().currency()).isEqualTo("VND");
        assertThat(inserted.getValue().status()).isEqualTo("ACTIVE");
        // Duplicates removed, codes upper-cased
        verify(roomRepository).replaceAmenities(inserted.getValue().roomId(), List.of("FREE_WIFI", "AIR_CONDITIONING"));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outboxExternalApi).record(eq(Topics.ROOM_CHANGED), eq(inserted.getValue().roomId().toString()), event.capture());
        assertThat(((RoomChangedEvent) event.getValue()).providerId()).isEqualTo(PROVIDER);
    }

    @Test
    void rejectsInvalidFieldsWithoutSavingOrPublishing() {
        RoomForm bad = new RoomForm("", "KING_BED", -1L, "EUR", 0, 5000, "CLOSED", List.of("SWIMMING_POOL"));

        RoomResult result = roomService.createRoom(PROVIDER, BRANCH, bad);

        assertThat(result.status()).isEqualTo(RoomResultStatus.INVALID_FORM);
        assertThat(result.errors()).containsOnlyKeys(
            "name", "roomType", "nightlyRate", "currency", "capacity", "baseQuantity", "status", "amenities");
        verify(roomRepository, never()).insert(any());
        verify(outboxExternalApi, never()).record(anyString(), anyString(), any());
    }

    @Test
    void cannotCreateRoomInAnotherProvidersBranch() {
        RoomResult result = roomService.createRoom(OTHER_PROVIDER, BRANCH, validForm());

        assertThat(result.status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        verify(roomRepository, never()).insert(any());
    }

    @Test
    void anotherProvidersRoomLooksMissing() {
        UUID roomId = UUID.randomUUID();
        roomIsStoredAs(storedRoom(roomId), List.of());

        assertThat(roomService.getRoom(OTHER_PROVIDER, roomId).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        assertThat(roomService.updateRoom(OTHER_PROVIDER, roomId, validForm()).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        verify(roomRepository, never()).update(any());
    }

    @Test
    void updateWithoutAmenitiesKeepsThemAndKeepsStatus() {
        UUID roomId = UUID.randomUUID();
        RoomModel stored = new RoomModel(roomId, BRANCH, null, "Old", "DOUBLE_BED", 1L, "VND", 2, 5, "INACTIVE",
            OffsetDateTime.now());
        roomIsStoredAs(stored, List.of("KITCHEN"));
        ArgumentCaptor<RoomModel> updated = ArgumentCaptor.forClass(RoomModel.class);

        RoomForm form = new RoomForm("New name", "SINGLE_TWIN_BED", 900_000L, "VND", 1, 3, null, null);
        RoomResult result = roomService.updateRoom(PROVIDER, roomId, form);

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        verify(roomRepository).update(updated.capture());
        assertThat(updated.getValue().status()).isEqualTo("INACTIVE");
        verify(roomRepository, never()).replaceAmenities(any(), anyCollection());
        verify(outboxExternalApi).record(eq(Topics.ROOM_CHANGED), eq(roomId.toString()), any());
    }

    @Test
    void addAmenityRejectsUnknownCode() {
        UUID roomId = UUID.randomUUID();
        roomIsStoredAs(storedRoom(roomId), List.of());

        RoomResult result = roomService.addAmenity(PROVIDER, roomId, "swimming_pool");

        assertThat(result.status()).isEqualTo(RoomResultStatus.INVALID_FORM);
        assertThat(result.errors()).containsKey("amenity");
        verify(roomRepository, never()).addAmenity(any(), any());
    }

    @Test
    void addAmenityStoresUpperCaseCodeAndPublishes() {
        UUID roomId = UUID.randomUUID();
        roomIsStoredAs(storedRoom(roomId), List.of("PETS_ALLOWED"));

        RoomResult result = roomService.addAmenity(PROVIDER, roomId, "pets_allowed");

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        verify(roomRepository).addAmenity(roomId, "PETS_ALLOWED");
        verify(outboxExternalApi).record(eq(Topics.ROOM_CHANGED), eq(roomId.toString()), any());
    }

    // ---------- Discount packages (CAT-8) ----------

    private static DiscountPackageSummary discount(UUID packageId, UUID owner, String type, String currency, String status) {
        return new DiscountPackageSummary(packageId, owner, "Premium", type,
            "PERCENT".equals(type) ? new java.math.BigDecimal("15") : new java.math.BigDecimal("100000"),
            currency, 1, status);
    }

    @Test
    void assignsActiveOwnPackageAndPutsItsTermsInTheEvent() {
        UUID roomId = UUID.randomUUID();
        UUID packageId = UUID.randomUUID();
        RoomModel withPackage = new RoomModel(roomId, BRANCH, packageId, "Deluxe Double", "DOUBLE_BED", 1_500_000L,
            "VND", 2, 5, "ACTIVE", OffsetDateTime.now());
        when(roomRepository.findById(roomId)).thenReturn(Optional.of(storedRoom(roomId)), Optional.of(withPackage));
        when(roomRepository.findAmenities(anyCollection())).thenReturn(Map.of());
        when(discountExternalApi.findPackage(packageId)).thenReturn(Optional.of(discount(packageId, PROVIDER, "PERCENT", null, "ACTIVE")));

        RoomResult result = roomService.assignPackage(PROVIDER, roomId, packageId);

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        verify(roomRepository).setPackage(roomId, packageId);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outboxExternalApi).record(eq(Topics.ROOM_CHANGED), eq(roomId.toString()), event.capture());
        RoomChangedEvent changed = (RoomChangedEvent) event.getValue();
        assertThat(changed.packageId()).isEqualTo(packageId);
        assertThat(changed.packageType()).isEqualTo("PERCENT");
        assertThat(changed.packageValue()).isEqualByComparingTo("15");
        assertThat(changed.packageVersion()).isEqualTo(1);
    }

    @Test
    void refusesCancelledForeignOrWrongCurrencyPackages() {
        UUID roomId = UUID.randomUUID();
        roomIsStoredAs(storedRoom(roomId), List.of());   // priced in VND
        UUID cancelled = UUID.randomUUID();
        UUID foreign = UUID.randomUUID();
        UUID audFixed = UUID.randomUUID();
        when(discountExternalApi.findPackage(cancelled)).thenReturn(Optional.of(discount(cancelled, PROVIDER, "PERCENT", null, "CANCELLED")));
        when(discountExternalApi.findPackage(foreign)).thenReturn(Optional.of(discount(foreign, OTHER_PROVIDER, "PERCENT", null, "ACTIVE")));
        when(discountExternalApi.findPackage(audFixed)).thenReturn(Optional.of(discount(audFixed, PROVIDER, "FIXED", "AUD", "ACTIVE")));

        assertThat(roomService.assignPackage(PROVIDER, roomId, cancelled).errors().get("packageId").code()).isEqualTo("PACKAGE_CANCELLED");
        assertThat(roomService.assignPackage(PROVIDER, roomId, foreign).errors().get("packageId").code()).isEqualTo("NOT_FOUND");
        assertThat(roomService.assignPackage(PROVIDER, roomId, audFixed).errors().get("packageId").code()).isEqualTo("CURRENCY_MISMATCH");
        assertThat(roomService.assignPackage(PROVIDER, roomId, null).errors().get("packageId").code()).isEqualTo("REQUIRED");
        verify(roomRepository, never()).setPackage(any(), any());
    }

    @Test
    void cannotChangeCurrencyAwayFromAFixedPackage() {
        UUID roomId = UUID.randomUUID();
        UUID packageId = UUID.randomUUID();
        roomIsStoredAs(new RoomModel(roomId, BRANCH, packageId, "Deluxe", "DOUBLE_BED", 1_500_000L, "VND", 2, 5,
            "ACTIVE", OffsetDateTime.now()), List.of());
        when(discountExternalApi.findPackage(packageId)).thenReturn(Optional.of(discount(packageId, PROVIDER, "FIXED", "VND", "ACTIVE")));

        RoomForm toAud = new RoomForm("Deluxe", "DOUBLE_BED", 9_000L, "AUD", 2, 5, null, null);
        RoomResult result = roomService.updateRoom(PROVIDER, roomId, toAud);

        assertThat(result.errors().get("currency").code()).isEqualTo("CURRENCY_MISMATCH");
        verify(roomRepository, never()).update(any());
    }

    // ---------- Archive (CAT-7) ----------

    @Test
    void archivesRoomAndRecordsRoomArchivedEvent() {
        UUID roomId = UUID.randomUUID();
        roomIsStoredAs(storedRoom(roomId), List.of());
        OffsetDateTime archivedAt = OffsetDateTime.now();
        when(roomRepository.archive(roomId)).thenReturn(Optional.of(archivedAt));

        RoomResult result = roomService.archiveRoom(PROVIDER, roomId);

        assertThat(result.status()).isEqualTo(RoomResultStatus.SUCCESS);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outboxExternalApi).record(eq(Topics.ROOM_ARCHIVED), eq(roomId.toString()), event.capture());
        RoomArchivedEvent archived = (RoomArchivedEvent) event.getValue();
        assertThat(archived.providerId()).isEqualTo(PROVIDER);
        assertThat(archived.branchId()).isEqualTo(BRANCH);
        assertThat(archived.archivedAt()).isEqualTo(archivedAt);
    }

    @Test
    void refusesToArchiveARoomWithActiveBookings() {
        UUID roomId = UUID.randomUUID();
        roomIsStoredAs(storedRoom(roomId), List.of());
        when(activeBookingChecker.hasActiveBookings(roomId)).thenReturn(true);

        RoomResult result = roomService.archiveRoom(PROVIDER, roomId);

        assertThat(result.status()).isEqualTo(RoomResultStatus.CONFLICT);
        assertThat(result.errors().get("room").code()).isEqualTo("ACTIVE_BOOKINGS");
        verify(roomRepository, never()).archive(any());
        verify(outboxExternalApi, never()).record(anyString(), anyString(), any());
    }

    @Test
    void anotherProvidersOrAnAlreadyArchivedRoomIsNotFound() {
        UUID roomId = UUID.randomUUID();
        roomIsStoredAs(storedRoom(roomId), List.of());
        assertThat(roomService.archiveRoom(OTHER_PROVIDER, roomId).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        verify(roomRepository, never()).archive(any());

        // Archived by a parallel request between the ownership check and the move
        when(roomRepository.archive(roomId)).thenReturn(Optional.empty());
        assertThat(roomService.archiveRoom(PROVIDER, roomId).status()).isEqualTo(RoomResultStatus.NOT_FOUND);
        verify(outboxExternalApi, never()).record(anyString(), anyString(), any());
    }
}
