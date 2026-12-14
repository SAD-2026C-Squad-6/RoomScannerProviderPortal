package shrinejar.roomscanner_catalogueservice.branch;

import java.util.List;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;

/** Branch operations for this module's controller only. */
interface BranchInternalApi {

    BranchResult createBranch(UUID providerId, BranchForm form);

    List<BranchView> listBranches(UUID providerId);

    BranchResult getBranch(UUID providerId, UUID branchId);

    BranchResult updateBranch(UUID providerId, UUID branchId, BranchForm form);
}
