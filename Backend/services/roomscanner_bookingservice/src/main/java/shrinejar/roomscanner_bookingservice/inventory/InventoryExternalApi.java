package shrinejar.roomscanner_bookingservice.inventory;

import java.time.LocalDate;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.room.model.RoomModel;

/** Free rooms per night, for the Booking feature. */
public interface InventoryExternalApi {

    /**
     * Holds rooms on every night from checkIn up to, not including, checkOut. Returns false and holds nothing when too
     * few are free. The caller has locked the room (RoomExternalApi.lock) in the same transaction.
     */
    boolean hold(short shardId, RoomModel lockedRoom, LocalDate checkIn, LocalDate checkOut, int quantity);

    /** Gives back what hold took, when a booking is declined or cancelled. */
    void release(short shardId, UUID roomId, LocalDate checkIn, LocalDate checkOut, int quantity);
}
