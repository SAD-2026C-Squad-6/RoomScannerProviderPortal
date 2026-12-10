package shrinejar.roomscanner_catalogueservice.room;

import java.util.List;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.shared.event.DiscountPackageCancelled;

/**
 * When a discount program is cancelled, removes it from every room that used it and records each
 * room's room-changed event, so Booking stops applying it to new quotes. Runs synchronously inside
 * the cancel transaction: the cancel, the room changes and the events are saved together or not at all.
 */
@Component
class RoomDiscountListener {

    private final RoomRepository roomRepository;
    private final RoomEventRecorder roomEventRecorder;

    RoomDiscountListener(RoomRepository roomRepository, RoomEventRecorder roomEventRecorder) {
        this.roomRepository = roomRepository;
        this.roomEventRecorder = roomEventRecorder;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void onPackageCancelled(DiscountPackageCancelled event) {
        for (UUID roomId : roomRepository.findIdsByPackage(event.packageId())) {
            roomRepository.setPackage(roomId, null);
            roomRepository.findById(roomId).ifPresent(room -> {
                List<String> amenities = roomRepository.findAmenities(List.of(roomId)).getOrDefault(roomId, List.of());
                roomEventRecorder.recordChanged(event.providerId(), room, amenities);
            });
        }
    }
}
