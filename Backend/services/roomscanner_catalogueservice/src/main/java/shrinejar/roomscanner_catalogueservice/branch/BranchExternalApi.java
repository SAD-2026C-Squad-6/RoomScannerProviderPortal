package shrinejar.roomscanner_catalogueservice.branch;

import java.util.UUID;

/** Branch information other modules may use (e.g. the room module checks ownership). */
public interface BranchExternalApi {

    /** True when the branch exists and belongs to the provider. */
    boolean isOwnedBy(UUID branchId, UUID providerId);
}
