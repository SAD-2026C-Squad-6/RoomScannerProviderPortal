package shrinejar.roomscanner_catalogueservice.branch;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.branch.model.BranchModel;
import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.shared.dto.BranchLocation;
import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;
import shrinejar.roomscanner_catalogueservice.shared.helper.Report;
import shrinejar.roomscanner_catalogueservice.shared.paging.Cursor;
import shrinejar.roomscanner_catalogueservice.shared.paging.CursorPage;
import shrinejar.roomscanner_catalogueservice.shared.paging.PageRequest;

/** C1 create a branch, C2 edit a branch, and the branch part of C8 (PP-ROOM-S01). */
@Service
class BranchService implements BranchInternalApi, BranchExternalApi {

    private static final Logger log = LoggerFactory.getLogger(BranchService.class);

    static final int NAME_MAX = 255;
    static final int ADDRESS_MAX = 500;

    private final BranchRepository branchRepository;
    private final CityExternalApi cityExternalApi;
    private final RoomExternalApi roomExternalApi;

    BranchService(BranchRepository branchRepository, CityExternalApi cityExternalApi, RoomExternalApi roomExternalApi) {
        this.branchRepository = branchRepository;
        this.cityExternalApi = cityExternalApi;
        this.roomExternalApi = roomExternalApi;
    }

    @Override
    @Transactional
    public BranchResult createBranch(UUID providerId, BranchForm form) {
        BranchForm clean = normalize(form);
        Map<String, FieldError> errors = validate(clean);
        if (!errors.isEmpty()) {
            return BranchResult.invalid(errors);
        }

        UUID branchId = UUID.randomUUID();
        branchRepository.insert(new BranchModel(branchId, providerId, clean.cityId(), clean.name(), clean.address(), 1));
        log.info("Branch {} created in {} for provider {}", branchId, clean.cityId(), providerId);
        return getBranch(providerId, branchId);
    }

    @Override
    public CursorPage<BranchView> listBranches(UUID providerId, PageRequest page) {
        Map<UUID, Integer> activeRooms = roomExternalApi.activeRoomCountsByBranch(providerId);
        List<BranchView> branches = branchRepository.findPageByProvider(providerId, page).stream()
            .map(branch -> branch.withActiveRoomCount(activeRooms.getOrDefault(branch.branchId(), 0)))
            .toList();
        return CursorPage.of(branches, page, branch -> new Cursor(branch.createdAt(), branch.branchId()));
    }

    @Override
    public BranchResult getBranch(UUID providerId, UUID branchId) {
        return currentView(providerId, branchId)
            .map(BranchResult::success)
            .orElseGet(BranchResult::notFound);
    }

    @Override
    @Transactional
    public BranchResult updateBranch(UUID providerId, UUID branchId, BranchForm form) {
        // Lock first: room creation in this branch waits until this edit commits (R14)
        Optional<BranchModel> locked = branchRepository.lockOwned(branchId, providerId);
        if (locked.isEmpty()) {
            return BranchResult.notFound();
        }

        BranchForm clean = normalize(form);
        Map<String, FieldError> errors = validate(clean);
        if (clean.version() == null) {
            Report.error(errors, "version", "REQUIRED", "Send the version you last read");
        }
        if (!errors.isEmpty()) {
            return BranchResult.invalid(errors);
        }

        BranchModel current = locked.get();
        if (clean.version() != current.version()) {
            Report.error(errors, "version", "STALE", "The branch was changed since you read it");
            return BranchResult.conflict(currentView(providerId, branchId).orElse(null), errors);
        }

        // Agreed (team): the city is fixed once the branch has any room, active or archived,
        // because rooms, quotes and review eligibility depend on the city's time zone
        if (!clean.cityId().equals(current.cityId()) && roomExternalApi.branchHasRooms(branchId)) {
            Report.error(errors, "cityId", "CITY_LOCKED", "The city cannot change once the branch has rooms");
            return BranchResult.conflict(currentView(providerId, branchId).orElse(null), errors);
        }

        branchRepository.update(new BranchModel(branchId, providerId, clean.cityId(), clean.name(), clean.address(), current.version()));
        log.info("Branch {} updated", branchId);
        return getBranch(providerId, branchId);
    }

    @Override
    public Optional<BranchLocation> lockOwnedBranch(UUID branchId, UUID providerId) {
        return branchRepository.lockOwnedLocation(branchId, providerId);
    }

    private Optional<BranchView> currentView(UUID providerId, UUID branchId) {
        return branchRepository.findByIdAndProvider(branchId, providerId)
            .map(branch -> branch.withActiveRoomCount(
                roomExternalApi.activeRoomCountsByBranch(providerId).getOrDefault(branchId, 0)));
    }

    private static BranchForm normalize(BranchForm form) {
        if (form == null) {
            return new BranchForm(null, null, null, null);
        }
        return new BranchForm(trim(form.name()), trim(form.address()), trim(form.cityId()), form.version());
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
