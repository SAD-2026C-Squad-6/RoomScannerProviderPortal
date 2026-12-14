package shrinejar.roomscanner_catalogueservice.branch;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResultStatus;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.Problems;

/** C1, C2 and the branch part of C8 (PP-ROOM-S01). */
@RestController
@RequestMapping("/branches")
class BranchController {

    private final BranchInternalApi branchInternalApi;
    private final IdempotencyExternalApi idempotencyExternalApi;

    BranchController(BranchInternalApi branchInternalApi, IdempotencyExternalApi idempotencyExternalApi) {
        this.branchInternalApi = branchInternalApi;
        this.idempotencyExternalApi = idempotencyExternalApi;
    }

    @PostMapping
    ResponseEntity<?> createBranch(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestHeader(name = IdempotencyKeyHeader.NAME, required = false) String idempotencyKey,
        @RequestBody BranchForm form) {

        BranchResult result = idempotencyExternalApi.once(
            new CreateRequest(providerId, idempotencyKey, "POST /branches", form), BranchResult.class,
            created -> created.status() == BranchResultStatus.SUCCESS,
            () -> branchInternalApi.createBranch(providerId, form));
        if (result.status() == BranchResultStatus.SUCCESS) {
            return ResponseEntity.created(URI.create("/branches/" + result.branch().branchId())).body(result.branch());
        }
        return toResponse(result);
    }

    @GetMapping
    List<BranchView> listBranches(@RequestHeader(ProviderIdHeader.NAME) UUID providerId) {
        return branchInternalApi.listBranches(providerId);
    }

    @GetMapping("/{branchId}")
    ResponseEntity<?> getBranch(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID branchId) {

        return toResponse(branchInternalApi.getBranch(providerId, branchId));
    }

    @PutMapping("/{branchId}")
    ResponseEntity<?> updateBranch(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID branchId,
        @RequestBody BranchForm form) {

        return toResponse(branchInternalApi.updateBranch(providerId, branchId, form));
    }

    private ResponseEntity<?> toResponse(BranchResult result) {
        return switch (result.status()) {
            case SUCCESS -> ResponseEntity.ok(result.branch());
            case INVALID_FORM -> Problems.of(ErrorCode.VALIDATION_FAILED, "Some fields are invalid.", result.errors());
            case NOT_FOUND -> Problems.of(ErrorCode.NOT_FOUND, "Branch not found.", null);
            case STATE_CONFLICT -> Problems.of(ErrorCode.STATE_CONFLICT, "The branch cannot be saved in its current state.",
                result.errors(), result.branch());
        };
    }
}
