package shrinejar.roomscanner_catalogueservice.branch.dto;

public enum BranchResultStatus {
    SUCCESS,
    INVALID_FORM,
    NOT_FOUND,
    /** Stale version, or a city change once the branch has rooms. */
    STATE_CONFLICT
}
