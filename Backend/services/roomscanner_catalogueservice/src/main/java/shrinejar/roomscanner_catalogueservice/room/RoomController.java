package shrinejar.roomscanner_catalogueservice.room;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;
import shrinejar.roomscanner_catalogueservice.room.dto.ArchivedRoomView;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomDetail;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomPatchForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResultStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;
import shrinejar.roomscanner_catalogueservice.shared.paging.CursorPage;
import shrinejar.roomscanner_catalogueservice.shared.paging.PageRequest;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiError;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** C3, C4, C6, C7 and the room part of C8, on the paths of the API contract. */
@RestController
@RequestMapping(ApiPaths.CATALOGUE)
class RoomController {

    private final RoomInternalApi roomInternalApi;
    private final IdempotencyExternalApi idempotencyExternalApi;

    RoomController(RoomInternalApi roomInternalApi, IdempotencyExternalApi idempotencyExternalApi) {
        this.roomInternalApi = roomInternalApi;
        this.idempotencyExternalApi = idempotencyExternalApi;
    }

    // C3: the room starts as DRAFT until Booking and payment accepts its price and quantity
    @PostMapping("/branches/{branchId}/rooms")
    ResponseEntity<?> createRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestHeader(name = IdempotencyKeyHeader.NAME, required = false) String idempotencyKey,
        @PathVariable UUID branchId,
        @RequestBody RoomForm form) {

        String operation = "POST " + ApiPaths.CATALOGUE + "/branches/" + branchId + "/rooms";
        RoomResult result = idempotencyExternalApi.once(
            new CreateRequest(providerId, idempotencyKey, operation, form), RoomResult.class,
            created -> created.status() == RoomResultStatus.SUCCESS,
            () -> roomInternalApi.createRoom(providerId, branchId, form));
        if (result.status() == RoomResultStatus.SUCCESS) {
            return ResponseEntity.created(URI.create(ApiPaths.CATALOGUE + "/rooms/" + result.room().roomId())).body(result.room());
        }
        return error(result, "Branch not found.");
    }

    @GetMapping("/rooms")
    CursorPage<RoomView> listRooms(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestParam(required = false) UUID branchId,
        @RequestParam(required = false) RoomStatus status,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit) {

        return roomInternalApi.listRooms(providerId, branchId, status, PageRequest.of(cursor, limit));
    }

    @GetMapping("/rooms/{roomId}")
    ResponseEntity<?> getRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        RoomResult result = roomInternalApi.getRoom(providerId, roomId);
        if (result.status() == RoomResultStatus.SUCCESS) {
            return ResponseEntity.ok(RoomDetail.withoutSellable(result.room()));
        }
        return error(result, "Room not found.");
    }

    @PatchMapping("/rooms/{roomId}")
    ResponseEntity<?> patchRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @RequestBody RoomPatchForm form) {

        RoomResult result = roomInternalApi.patchRoom(providerId, roomId, form);
        if (result.status() == RoomResultStatus.SUCCESS) {
            return ResponseEntity.ok(result.room());
        }
        return error(result, "Room not found.");
    }

    // C7: 202 Accepted, because the archive finishes when Booking and payment answers room.closed.
    // A repeated request gets the current state: 202 while that is pending, 200 once the room is archived.
    @PostMapping("/rooms/{roomId}/archive")
    ResponseEntity<?> archiveRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        RoomResult result = roomInternalApi.requestArchive(providerId, roomId);
        return switch (result.status()) {
            case SUCCESS -> ResponseEntity.status(HttpStatus.ACCEPTED).body(result.room());
            case NOT_FOUND -> getArchivedRoom(providerId, roomId);
            default -> error(result, "Room not found.");
        };
    }

    @GetMapping("/archived-rooms")
    CursorPage<ArchivedRoomView> listArchivedRooms(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit) {

        return roomInternalApi.listArchivedRooms(providerId, PageRequest.of(cursor, limit));
    }

    @GetMapping("/archived-rooms/{roomId}")
    ResponseEntity<?> getArchivedRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        return roomInternalApi.getArchivedRoom(providerId, roomId)
            .<ResponseEntity<?>>map(ResponseEntity::ok)
            .orElseGet(() -> ApiError.response(ErrorCode.NOT_FOUND, "Room not found."));
    }

    private static ResponseEntity<?> error(RoomResult result, String notFoundMessage) {
        return switch (result.status()) {
            case SUCCESS -> throw new IllegalStateException("Not an error");
            case INVALID_FORM -> ApiError.response(ErrorCode.INVALID_VALUE, "Some fields are invalid.", result.errors());
            case NOT_FOUND -> ApiError.response(ErrorCode.NOT_FOUND, notFoundMessage);
            case STATE_CONFLICT -> ApiError.response(ErrorCode.VERSION_CONFLICT, "The room cannot be changed in its current state.",
                result.errors(), result.room());
        };
    }
}
