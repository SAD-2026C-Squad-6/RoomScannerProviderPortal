package shrinejar.roomscanner_catalogueservice.room;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;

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
        return accessTo(roomRepository.findById(roomId), roomId, providerId);
    }

    // MANDATORY: without the caller's transaction the lock would be released at once
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RoomAccess lockForChange(UUID roomId, UUID providerId) {
        return accessTo(roomRepository.lockById(roomId), roomId, providerId);
    }

    private RoomAccess accessTo(Optional<RoomModel> found, UUID roomId, UUID providerId) {
        return found
            .filter(room -> room.providerId().equals(providerId))
            .map(room -> room.status() == RoomStatus.ACTIVE ? RoomAccess.ACTIVE : RoomAccess.NOT_ACTIVE)
            // An archived room stays readable to its owner, who can open it from a booking (C7, C8)
            .orElseGet(() -> roomRepository.findArchived(roomId, providerId).isPresent() ? RoomAccess.NOT_ACTIVE : RoomAccess.MISSING);
    }

    @Override
    public Optional<Integer> currentVersion(UUID roomId) {
        return roomRepository.findById(roomId).map(RoomModel::version);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int raiseVersion(UUID roomId) {
        return roomRepository.raiseVersion(roomId);
    }

    @Override
    public Map<UUID, RoomContent> activeRooms(Collection<UUID> roomIds) {
        return roomRepository.findActiveContent(roomIds);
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
