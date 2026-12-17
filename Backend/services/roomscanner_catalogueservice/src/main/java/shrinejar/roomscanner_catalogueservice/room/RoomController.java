package shrinejar.roomscanner_catalogueservice.room;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomAmenitiesForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomPatchForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResultStatus;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.Problems;

/** C3, C4, C6, C7 and the room part of C8, on the paths proposed in the development guide. */
@RestController
class RoomController {

    private final RoomInternalApi roomInternalApi;
    private final IdempotencyExternalApi idempotencyExternalApi;

    RoomController(RoomInternalApi roomInternalApi, IdempotencyExternalApi idempotencyExternalApi) {
        this.roomInternalApi = roomInternalApi;
        this.idempotencyExternalApi = idempotencyExternalApi;
    }

    // C3: the room starts as DRAFT until Booking and payment accepts its price and quantity
    @PostMapping("/rooms")
    ResponseEntity<?> createRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestHeader(name = IdempotencyKeyHeader.NAME, required = false) String idempotencyKey,
        @RequestBody RoomForm form) {

        RoomResult result = idempotencyExternalApi.once(
            new CreateRequest(providerId, idempotencyKey, "POST /rooms", form), RoomResult.class,
            created -> created.status() == RoomResultStatus.SUCCESS,
            () -> roomInternalApi.createRoom(providerId, form));
        if (result.status() == RoomResultStatus.SUCCESS) {
            return ResponseEntity.created(URI.create("/rooms/" + result.room().roomId())).body(result.room());
        }
        return toResponse(result, "Branch not found.");
    }

    @GetMapping("/branches/{branchId}/rooms")
    ResponseEntity<?> listRooms(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID branchId) {

        return roomInternalApi.listRooms(providerId, branchId)
            .<ResponseEntity<?>>map(ResponseEntity::ok)
            .orElseGet(() -> Problems.of(ErrorCode.NOT_FOUND, "Branch not found.", null));
    }

    @GetMapping("/rooms/{roomId}")
    ResponseEntity<?> getRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        return toResponse(roomInternalApi.getRoom(providerId, roomId), "Room not found.");
    }

    @PatchMapping("/rooms/{roomId}")
    ResponseEntity<?> patchRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @RequestBody RoomPatchForm form) {

        return toResponse(roomInternalApi.patchRoom(providerId, roomId, form), "Room not found.");
    }

    @PutMapping("/rooms/{roomId}/amenities")
    ResponseEntity<?> replaceAmenities(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @RequestBody RoomAmenitiesForm form) {

        return toResponse(roomInternalApi.replaceAmenities(providerId, roomId, form), "Room not found.");
    }

    // C7: 202 Accepted, because the archive finishes when Booking and payment answers room.closed
    @DeleteMapping("/rooms/{roomId}")
    ResponseEntity<?> archiveRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        RoomResult result = roomInternalApi.requestArchive(providerId, roomId);
        if (result.status() == RoomResultStatus.SUCCESS) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(result.room());
        }
        return toResponse(result, "Room not found.");
    }

    private ResponseEntity<?> toResponse(RoomResult result, String notFoundDetail) {
        return switch (result.status()) {
            case SUCCESS -> ResponseEntity.ok(result.room());
            case INVALID_FORM -> Problems.of(ErrorCode.VALIDATION_FAILED, "Some fields are invalid.", result.errors());
            case NOT_FOUND -> Problems.of(ErrorCode.NOT_FOUND, notFoundDetail, null);
            case STATE_CONFLICT -> Problems.of(ErrorCode.STATE_CONFLICT, "The room cannot be changed in its current state.",
                result.errors(), result.room());
        };
    }
}
