package shrinejar.roomscanner_catalogueservice.branch;

import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.shared.paging.CursorPage;
import shrinejar.roomscanner_catalogueservice.shared.paging.PageRequest;

/** Branch operations for this module's controller only. */
interface BranchInternalApi {

    BranchResult createBranch(UUID providerId, BranchForm form);

    CursorPage<BranchView> listBranches(UUID providerId, PageRequest page);

    BranchResult getBranch(UUID providerId, UUID branchId);

    BranchResult updateBranch(UUID providerId, UUID branchId, BranchForm form);
}
