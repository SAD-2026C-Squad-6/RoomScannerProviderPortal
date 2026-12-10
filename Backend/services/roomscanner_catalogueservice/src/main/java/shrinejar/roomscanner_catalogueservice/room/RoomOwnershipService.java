package shrinejar.roomscanner_catalogueservice.room;

import java.util.UUID;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.branch.BranchExternalApi;

/**
 * Ownership checks for other modules. Kept apart from RoomService so a module that RoomService
 * depends on (the image module) can still check room ownership without a dependency cycle.
 */
@Service
class RoomOwnershipService implements RoomExternalApi {

    private final RoomRepository roomRepository;
    private final BranchExternalApi branchExternalApi;

    RoomOwnershipService(RoomRepository roomRepository, BranchExternalApi branchExternalApi) {
        this.roomRepository = roomRepository;
        this.branchExternalApi = branchExternalApi;
    }

    @Override
    public boolean isOwnedBy(UUID roomId, UUID providerId) {
        return roomRepository.findById(roomId)
            .map(room -> branchExternalApi.isOwnedBy(room.branchId(), providerId))
            .orElse(false);
    }
}
