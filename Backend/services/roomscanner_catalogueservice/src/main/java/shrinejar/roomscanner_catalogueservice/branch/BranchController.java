package shrinejar.roomscanner_catalogueservice.branch;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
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
import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** CAT-2: a provider creates, lists, views and edits its branches (PP-ROOM-S01). */
@RestController
@RequestMapping("/branches")
class BranchController {

    private final BranchInternalApi branchInternalApi;

    BranchController(BranchInternalApi branchInternalApi) {
        this.branchInternalApi = branchInternalApi;
    }

    @PostMapping
    ResponseEntity<?> createBranch(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestBody BranchForm form) {

        BranchResult result = branchInternalApi.createBranch(providerId, form);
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
            case INVALID_FORM -> problem(HttpStatus.BAD_REQUEST, "Some fields are invalid.", result.errors());
            case NOT_FOUND -> problem(HttpStatus.NOT_FOUND, "Branch not found.", Map.of());
        };
    }

    // Error body: RFC 9457 ProblemDetail plus an "errors" map of field -> {code, message}, as in the Account Service
    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail, Map<String, FieldError> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        if (!errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        return ResponseEntity.status(status).body(problem);
    }
}
