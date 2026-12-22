package shrinejar.roomscanner_catalogueservice.branch.dto;

import java.util.Map;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/** On STATE_CONFLICT, branch holds the current data so the client can show it (Shared rules, "Concurrent edits"). */
public record BranchResult(
    BranchResultStatus status,
    BranchView branch,
    Map<String, FieldError> errors) {

    public static BranchResult success(BranchView branch) {
        return new BranchResult(BranchResultStatus.SUCCESS, branch, Map.of());
    }

    public static BranchResult invalid(Map<String, FieldError> errors) {
        return new BranchResult(BranchResultStatus.INVALID_FORM, null, errors);
    }

    public static BranchResult notFound() {
        return new BranchResult(BranchResultStatus.NOT_FOUND, null, Map.of());
    }

    public static BranchResult conflict(BranchView current, Map<String, FieldError> errors) {
        return new BranchResult(BranchResultStatus.STATE_CONFLICT, current, errors);
    }
}
