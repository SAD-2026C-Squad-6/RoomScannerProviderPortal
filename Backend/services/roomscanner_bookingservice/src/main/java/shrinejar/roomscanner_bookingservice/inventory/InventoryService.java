package shrinejar.roomscanner_bookingservice.inventory;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_bookingservice.room.model.RoomModel;

@Service
class InventoryService implements InventoryExternalApi {

    private final NightRepository nightRepository;

    InventoryService(NightRepository nightRepository) {
        this.nightRepository = nightRepository;
    }

    @Override
    public boolean hold(short shardId, RoomModel lockedRoom, LocalDate checkIn, LocalDate checkOut, int quantity) {
        if (findFree(shardId, lockedRoom, checkIn, checkOut) < quantity) {
            return false;
        }
        nightRepository.hold(shardId, lockedRoom.roomId(), checkIn, checkOut, quantity);
        return true;
    }

    @Override
    public void release(short shardId, UUID roomId, LocalDate checkIn, LocalDate checkOut, int quantity) {
        nightRepository.release(shardId, roomId, checkIn, checkOut, quantity);
    }

    // The busiest night decides
    private int findFree(short shardId, RoomModel room, LocalDate checkIn, LocalDate checkOut) {
        return room.baseQuantity() - nightRepository.findMostHeld(shardId, room.roomId(), checkIn, checkOut);
    }
}
