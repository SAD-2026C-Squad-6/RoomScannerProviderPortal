package shrinejar.roomscanner_bookingservice.inventory;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;

/** Prices and free rooms, for the Booking feature and the Customer Portal's requests. */
public interface InventoryExternalApi {

    /**
     * Gives a price that is valid for 15 minutes. It holds no rooms: only a paid booking does.
     *
     * @throws shrinejar.roomscanner_bookingservice.partner.PartnerException when the stay is impossible or sold out
     */
    QuoteModel createQuote(short shardId, StayRequest stay);

    Optional<QuoteModel> findQuote(short shardId, UUID providerId, UUID quoteId);

    /**
     * Holds rooms on every night from checkIn up to, not including, checkOut. Returns false and holds nothing when too
     * few are free. The caller has locked the room (RoomExternalApi.lock) in the same transaction.
     */
    boolean hold(short shardId, RoomModel lockedRoom, LocalDate checkIn, LocalDate checkOut, int quantity);

    /** Gives back what hold took, when a booking is declined or cancelled. */
    void release(short shardId, UUID roomId, LocalDate checkIn, LocalDate checkOut, int quantity);
}
