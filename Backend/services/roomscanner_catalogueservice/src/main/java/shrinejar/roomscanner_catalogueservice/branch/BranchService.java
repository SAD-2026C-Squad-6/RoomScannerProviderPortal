package shrinejar.roomscanner_catalogueservice.branch;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.branch.model.BranchModel;
import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;
import shrinejar.roomscanner_catalogueservice.shared.helper.Report;

@Service
class BranchService implements BranchInternalApi, BranchExternalApi {

    static final int NAME_MAX = 255;
    static final int ADDRESS_MAX = 500;

    private final BranchRepository branchRepository;
    private final CityExternalApi cityExternalApi;

    BranchService(BranchRepository branchRepository, CityExternalApi cityExternalApi) {
        this.branchRepository = branchRepository;
        this.cityExternalApi = cityExternalApi;
    }

    @Override
    public BranchResult createBranch(UUID providerId, BranchForm form) {
        BranchForm clean = normalize(form);
        Map<String, FieldError> errors = validate(clean);
        if (!errors.isEmpty()) {
            return BranchResult.invalid(errors);
        }

        UUID branchId = UUID.randomUUID();
        branchRepository.insert(new BranchModel(branchId, providerId, clean.cityId(), clean.name(), clean.address()));

        return getBranch(providerId, branchId);
    }

    @Override
    public List<BranchView> listBranches(UUID providerId) {
        return branchRepository.findAllByProvider(providerId);
    }

    @Override
    public BranchResult getBranch(UUID providerId, UUID branchId) {
        return branchRepository.findByIdAndProvider(branchId, providerId)
            .map(BranchResult::success)
            .orElseGet(BranchResult::notFound);
    }

    @Override
    public BranchResult updateBranch(UUID providerId, UUID branchId, BranchForm form) {
        BranchForm clean = normalize(form);
        Map<String, FieldError> errors = validate(clean);
        if (!errors.isEmpty()) {
            return BranchResult.invalid(errors);
        }

        // Only the owner's branch is updated; another provider's branch looks the same as a missing one
        boolean updated = branchRepository.update(new BranchModel(branchId, providerId, clean.cityId(), clean.name(), clean.address()));
        if (!updated) {
            return BranchResult.notFound();
        }

        return getBranch(providerId, branchId);
    }

    @Override
    public boolean isOwnedBy(UUID branchId, UUID providerId) {
        return branchRepository.existsByIdAndProvider(branchId, providerId);
    }

    private static BranchForm normalize(BranchForm form) {
        if (form == null) {
            return new BranchForm(null, null, null);
        }
        return new BranchForm(trim(form.name()), trim(form.address()), trim(form.cityId()));
    }

    private Map<String, FieldError> validate(BranchForm form) {
        Map<String, FieldError> errors = new LinkedHashMap<>();

        if (form.name() == null || form.name().isEmpty()) {
            Report.error(errors, "name", "REQUIRED", "Branch name is required");
        } else if (form.name().length() > NAME_MAX) {
            Report.error(errors, "name", "TOO_LONG", "Branch name must be at most " + NAME_MAX + " characters");
        }

        if (form.address() == null || form.address().isEmpty()) {
            Report.error(errors, "address", "REQUIRED", "Address is required");
        } else if (form.address().length() > ADDRESS_MAX) {
            Report.error(errors, "address", "TOO_LONG", "Address must be at most " + ADDRESS_MAX + " characters");
        }

        // PP-ROOM-S01: the branch's city must be in the squad's subregion, i.e. in the city list
        if (form.cityId() == null || form.cityId().isEmpty()) {
            Report.error(errors, "cityId", "REQUIRED", "City is required");
        } else if (cityExternalApi.findCity(form.cityId()).isEmpty()) {
            Report.error(errors, "cityId", "OUTSIDE_SUBREGION", "City is not in the supported subregion");
        }

        return errors;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
