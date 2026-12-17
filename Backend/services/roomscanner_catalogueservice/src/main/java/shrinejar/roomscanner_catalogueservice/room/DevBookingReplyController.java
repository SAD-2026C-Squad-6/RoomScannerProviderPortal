package shrinejar.roomscanner_catalogueservice.room;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.shared.event.RoomClosedMessage;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomSellableMessage;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiError;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;

/**
 * DEVELOPMENT ONLY (active with the "dev" Spring profile): stands in for Booking and payment's Kafka replies
 * while Booking and payment does not send them yet, so rooms can be activated and archives finished locally.
 * Never enable the "dev" profile in a deployment.
 */
@Profile("dev")
@RestController
@RequestMapping("/dev/booking-replies")
class DevBookingReplyController {

    record SellableBody(Boolean accepted, String reason) {}

    private final RoomLifecycleApi roomLifecycleApi;

    DevBookingReplyController(RoomLifecycleApi roomLifecycleApi) {
        this.roomLifecycleApi = roomLifecycleApi;
    }

    // Simulates room.sellable; body {"accepted": true} or {"accepted": false, "reason": "..."}
    @PostMapping("/rooms/{roomId}/sellable")
    ResponseEntity<?> roomSellable(@PathVariable UUID roomId, @RequestBody(required = false) SellableBody body) {
        boolean accepted = body == null || body.accepted() == null || body.accepted();
        boolean changed = roomLifecycleApi.onRoomSellable(new RoomSellableMessage(roomId, accepted, body == null ? null : body.reason()));
        return ResponseEntity.ok(Map.of("applied", changed));
    }

    // Simulates room.closed for the room's open archive request
    @PostMapping("/rooms/{roomId}/closed")
    ResponseEntity<?> roomClosed(@PathVariable UUID roomId) {
        return roomLifecycleApi.openArchiveRequest(roomId)
            .<ResponseEntity<?>>map(requestId -> ResponseEntity.ok(Map.of("applied",
                roomLifecycleApi.onRoomClosed(new RoomClosedMessage(roomId, requestId, OffsetDateTime.now())))))
            .orElseGet(() -> ApiError.response(ErrorCode.VERSION_CONFLICT, "The room has no open archive request."));
    }
}
