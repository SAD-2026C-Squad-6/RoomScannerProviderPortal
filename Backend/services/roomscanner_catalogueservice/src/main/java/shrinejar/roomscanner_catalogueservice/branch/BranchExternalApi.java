package shrinejar.roomscanner_catalogueservice.branch;

import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.BranchLocation;

/** Branch information other modules may use (the room module). */
public interface BranchExternalApi {

    /** True when the branch exists and belongs to the provider. */
    boolean isOwnedBy(UUID branchId, UUID providerId);

    /**
     * Locks the provider's branch row until the caller's transaction ends and returns where it is.
     * Room creation (C3) holds this lock so a concurrent city change (C2) cannot slip in (R14).
     * Empty when the branch does not exist or belongs to another provider. Needs a transaction.
     */
    Optional<BranchLocation> lockOwnedBranch(UUID branchId, UUID providerId);
}
