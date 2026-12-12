package shrinejar.roomscanner_catalogueservice.room;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

/**
 * Room facts for other modules. Kept apart from RoomService, and depending only on the room repository,
 * so modules that RoomService itself uses (branch, image) can call it without a dependency cycle.
 */
@Service
class RoomOwnershipService implements RoomExternalApi {

    private final RoomRepository roomRepository;

    RoomOwnershipService(RoomRepository roomRepository) {
        this.roomRepository = roomRepository;
    }

    @Override
    public RoomAccess accessFor(UUID roomId, UUID providerId) {
        return roomRepository.findById(roomId)
            .filter(room -> room.providerId().equals(providerId))
            .map(room -> "ACTIVE".equals(room.status()) ? RoomAccess.ACTIVE : RoomAccess.NOT_ACTIVE)
            // An archived room stays readable to its owner, who can open it from a booking (C7, C8)
            .orElseGet(() -> roomRepository.findArchived(roomId, providerId).isPresent() ? RoomAccess.NOT_ACTIVE : RoomAccess.MISSING);
    }

    @Override
    public Map<UUID, Integer> activeRoomCountsByBranch(UUID providerId) {
        return roomRepository.countActiveByBranch(providerId);
    }

    @Override
    public boolean branchHasRooms(UUID branchId) {
        return roomRepository.branchHasRooms(branchId);
    }
}
