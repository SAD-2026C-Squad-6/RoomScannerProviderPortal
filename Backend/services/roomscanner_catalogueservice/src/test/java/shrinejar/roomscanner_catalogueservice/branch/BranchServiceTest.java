package shrinejar.roomscanner_catalogueservice.branch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResultStatus;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.branch.model.BranchModel;
import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

class BranchServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final CityView DA_NANG = new CityView("VN-DAD", "Da Nang", "VN", "Asia/Ho_Chi_Minh");

    private BranchRepository branchRepository;
    private CityExternalApi cityExternalApi;
    private BranchService branchService;

    @BeforeEach
    void setUp() {
        branchRepository = mock(BranchRepository.class);
        cityExternalApi = mock(CityExternalApi.class);
        branchService = new BranchService(branchRepository, cityExternalApi);

        when(cityExternalApi.findCity("VN-DAD")).thenReturn(Optional.of(DA_NANG));
        when(cityExternalApi.findCity("FR-PAR")).thenReturn(Optional.empty());
    }

    @Test
    void createsBranchInSubregionCityWithTrimmedFields() {
        when(branchRepository.findByIdAndProvider(any(), any()))
            .thenAnswer(inv -> Optional.of(new BranchView(inv.getArgument(0), "Beach Branch", "1 Vo Nguyen Giap", "VN-DAD", "Da Nang", "VN")));

        BranchResult result = branchService.createBranch(PROVIDER, new BranchForm("  Beach Branch ", " 1 Vo Nguyen Giap ", "VN-DAD"));

        assertThat(result.status()).isEqualTo(BranchResultStatus.SUCCESS);
        assertThat(result.branch().cityName()).isEqualTo("Da Nang");
        verify(branchRepository).insert(any(BranchModel.class));
    }

    @Test
    void rejectsCityOutsideSubregion() {
        BranchResult result = branchService.createBranch(PROVIDER, new BranchForm("Paris Branch", "1 Rue", "FR-PAR"));

        assertThat(result.status()).isEqualTo(BranchResultStatus.INVALID_FORM);
        assertThat(result.errors()).containsKey("cityId");
        assertThat(result.errors().get("cityId").code()).isEqualTo("OUTSIDE_SUBREGION");
        verify(branchRepository, never()).insert(any());
    }

    @Test
    void reportsEveryMissingField() {
        BranchResult result = branchService.createBranch(PROVIDER, new BranchForm(" ", null, ""));

        assertThat(result.status()).isEqualTo(BranchResultStatus.INVALID_FORM);
        assertThat(result.errors()).containsOnlyKeys("name", "address", "cityId");
    }

    @Test
    void anotherProvidersBranchIsNotFoundOnUpdate() {
        when(branchRepository.update(any())).thenReturn(false);

        BranchResult result = branchService.updateBranch(PROVIDER, UUID.randomUUID(), new BranchForm("Name", "Address", "VN-DAD"));

        assertThat(result.status()).isEqualTo(BranchResultStatus.NOT_FOUND);
    }
}
