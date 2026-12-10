package shrinejar.roomscanner_catalogueservice.room;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomPackageForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResultStatus;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.Problems;

/** CAT-3, CAT-4, CAT-6: a provider manages the rooms of its branches. */
@RestController
class RoomController {

    private final RoomInternalApi roomInternalApi;

    RoomController(RoomInternalApi roomInternalApi) {
        this.roomInternalApi = roomInternalApi;
    }

    @PostMapping("/branches/{branchId}/rooms")
    ResponseEntity<?> createRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID branchId,
        @RequestBody RoomForm form) {

        RoomResult result = roomInternalApi.createRoom(providerId, branchId, form);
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
            .orElseGet(() -> Problems.of(HttpStatus.NOT_FOUND, "Branch not found.", null));
    }

    @GetMapping("/rooms/{roomId}")
    ResponseEntity<?> getRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        return toResponse(roomInternalApi.getRoom(providerId, roomId), "Room not found.");
    }

    @PutMapping("/rooms/{roomId}")
    ResponseEntity<?> updateRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @RequestBody RoomForm form) {

        return toResponse(roomInternalApi.updateRoom(providerId, roomId, form), "Room not found.");
    }

    @PutMapping("/rooms/{roomId}/amenities/{amenityCode}")
    ResponseEntity<?> addAmenity(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @PathVariable String amenityCode) {

        return toResponse(roomInternalApi.addAmenity(providerId, roomId, amenityCode), "Room not found.");
    }

    @DeleteMapping("/rooms/{roomId}/amenities/{amenityCode}")
    ResponseEntity<?> removeAmenity(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @PathVariable String amenityCode) {

        return toResponse(roomInternalApi.removeAmenity(providerId, roomId, amenityCode), "Room not found.");
    }

    // CAT-8: which Premium discount package applies to the room
    @PutMapping("/rooms/{roomId}/discount-package")
    ResponseEntity<?> assignPackage(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId,
        @RequestBody RoomPackageForm form) {

        UUID packageId = form == null ? null : form.packageId();
        return toResponse(roomInternalApi.assignPackage(providerId, roomId, packageId), "Room not found.");
    }

    @DeleteMapping("/rooms/{roomId}/discount-package")
    ResponseEntity<?> removePackage(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        return toResponse(roomInternalApi.removePackage(providerId, roomId), "Room not found.");
    }

    // CAT-7: deleting a room moves it to the archive (PP-ROOM-S04); 204 on success
    @DeleteMapping("/rooms/{roomId}")
    ResponseEntity<?> archiveRoom(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID roomId) {

        RoomResult result = roomInternalApi.archiveRoom(providerId, roomId);
        if (result.status() == RoomResultStatus.SUCCESS) {
            return ResponseEntity.noContent().build();
        }
        return toResponse(result, "Room not found.");
    }

    @GetMapping("/branches/{branchId}/archived-rooms")
    ResponseEntity<?> listArchivedRooms(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @PathVariable UUID branchId) {

        return roomInternalApi.listArchivedRooms(providerId, branchId)
            .<ResponseEntity<?>>map(ResponseEntity::ok)
            .orElseGet(() -> Problems.of(HttpStatus.NOT_FOUND, "Branch not found.", null));
    }

    private ResponseEntity<?> toResponse(RoomResult result, String notFoundDetail) {
        return switch (result.status()) {
            case SUCCESS -> ResponseEntity.ok(result.room());
            case INVALID_FORM -> Problems.of(HttpStatus.BAD_REQUEST, "Some fields are invalid.", result.errors());
            case NOT_FOUND -> Problems.of(HttpStatus.NOT_FOUND, notFoundDetail, null);
            case CONFLICT -> Problems.of(HttpStatus.CONFLICT, "The room cannot be changed in its current state.", result.errors());
        };
    }
}
