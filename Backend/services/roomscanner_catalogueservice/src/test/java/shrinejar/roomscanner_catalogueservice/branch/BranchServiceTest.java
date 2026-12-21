package shrinejar.roomscanner_catalogueservice.branch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResultStatus;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.branch.model.BranchModel;
import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

class BranchServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final UUID BRANCH = UUID.randomUUID();

    private BranchRepository branchRepository;
    private RoomExternalApi roomExternalApi;
    private BranchService branchService;

    @BeforeEach
    void setUp() {
        branchRepository = mock(BranchRepository.class);
        CityExternalApi cityExternalApi = mock(CityExternalApi.class);
        roomExternalApi = mock(RoomExternalApi.class);
        branchService = new BranchService(branchRepository, cityExternalApi, roomExternalApi);

        when(cityExternalApi.findCity("VN-DAD")).thenReturn(Optional.of(new CityView("VN-DAD", "Da Nang", "VN", "Asia/Ho_Chi_Minh")));
        when(cityExternalApi.findCity("VN-HOI")).thenReturn(Optional.of(new CityView("VN-HOI", "Hoi An", "VN", "Asia/Ho_Chi_Minh")));
        when(cityExternalApi.findCity("FR-PAR")).thenReturn(Optional.empty());
        when(roomExternalApi.activeRoomCountsByBranch(any())).thenReturn(Map.of());
        when(branchRepository.findByIdAndProvider(any(), any())).thenAnswer(inv ->
            Optional.of(new BranchView(inv.getArgument(0), "Beach", "1 Road", "VN-DAD", "Da Nang", "VN",
                "Asia/Ho_Chi_Minh", null, 1, OffsetDateTime.now(), OffsetDateTime.now(), 0)));
    }

    private void branchIsLocked(String cityId, int version) {
        when(branchRepository.lockOwned(BRANCH, PROVIDER))
            .thenReturn(Optional.of(new BranchModel(BRANCH, PROVIDER, cityId, "Beach", "1 Road", version)));
    }

    @Test
    void createsBranchInSubregionCityWithTrimmedFields() {
        BranchResult result = branchService.createBranch(PROVIDER, new BranchForm("  Beach ", " 1 Road ", "VN-DAD", null));

        assertThat(result.status()).isEqualTo(BranchResultStatus.SUCCESS);
        ArgumentCaptor<BranchModel> inserted = ArgumentCaptor.forClass(BranchModel.class);
        verify(branchRepository).insert(inserted.capture());
        assertThat(inserted.getValue().name()).isEqualTo("Beach");
        assertThat(inserted.getValue().address()).isEqualTo("1 Road");
        assertThat(inserted.getValue().providerId()).isEqualTo(PROVIDER);
    }

    @Test
    void rejectsCityOutsideSubregionAndReportsEveryMissingField() {
        assertThat(branchService.createBranch(PROVIDER, new BranchForm("P", "1 Rue", "FR-PAR", null)).errors().get("cityId").code())
            .isEqualTo("OUTSIDE_SUBREGION");
        assertThat(branchService.createBranch(PROVIDER, new BranchForm(" ", null, "", null)).errors())
            .containsOnlyKeys("name", "address", "cityId");
        verify(branchRepository, never()).insert(any());
    }

    @Test
    void anotherProvidersBranchIsNotFoundOnUpdate() {
        when(branchRepository.lockOwned(BRANCH, PROVIDER)).thenReturn(Optional.empty());

        assertThat(branchService.updateBranch(PROVIDER, BRANCH, new BranchForm("N", "A", "VN-DAD", 1)).status())
            .isEqualTo(BranchResultStatus.NOT_FOUND);
    }

    @Test
    void staleVersionIsAConflictWithTheCurrentData() {
        branchIsLocked("VN-DAD", 3);

        BranchResult result = branchService.updateBranch(PROVIDER, BRANCH, new BranchForm("N", "A", "VN-DAD", 2));

        assertThat(result.status()).isEqualTo(BranchResultStatus.STATE_CONFLICT);
        assertThat(result.errors().get("version").code()).isEqualTo("STALE");
        assertThat(result.branch()).isNotNull();
        verify(branchRepository, never()).update(any());
    }

    @Test
    void cityIsLockedOnceTheBranchHasRoomsButOtherFieldsCanChange() {
        branchIsLocked("VN-DAD", 1);
        when(roomExternalApi.branchHasRooms(BRANCH)).thenReturn(true);

        BranchResult moved = branchService.updateBranch(PROVIDER, BRANCH, new BranchForm("N", "A", "VN-HOI", 1));
        assertThat(moved.status()).isEqualTo(BranchResultStatus.STATE_CONFLICT);
        assertThat(moved.errors().get("cityId").code()).isEqualTo("CITY_LOCKED");

        BranchResult renamed = branchService.updateBranch(PROVIDER, BRANCH, new BranchForm("New name", "A", "VN-DAD", 1));
        assertThat(renamed.status()).isEqualTo(BranchResultStatus.SUCCESS);
        verify(branchRepository).update(new BranchModel(BRANCH, PROVIDER, "VN-DAD", "New name", "A", 1));
    }

    @Test
    void editWithoutVersionIsInvalid() {
        branchIsLocked("VN-DAD", 1);

        assertThat(branchService.updateBranch(PROVIDER, BRANCH, new BranchForm("N", "A", "VN-DAD", null)).errors())
            .containsKey("version");
    }
}
