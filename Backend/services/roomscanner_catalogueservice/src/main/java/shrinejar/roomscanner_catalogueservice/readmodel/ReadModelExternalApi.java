package shrinejar.roomscanner_catalogueservice.readmodel;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;

/**
 * Prices and free rooms from Booking and payment's Availability Read Model (Redis, read-only here). This service
 * never stores them: every page reads them again (R2).
 */
public interface ReadModelExternalApi {

    /**
     * Reads the given ACTIVE rooms in one Redis round trip. With a stay, each room's available quantity is its
     * lowest free count over the stay's nights; without one only the price is read. Every room asked for is in the
     * answer; one the read model cannot answer for is {@link RoomOffer#CHECK_AVAILABILITY}. Keys missing for these
     * rooms raise one READ_MODEL_KEY_MISSING for the whole call.
     */
    Map<UUID, RoomOffer> read(Collection<UUID> activeRoomIds, Stay stay);

    /** A provider's available quantity: the sum over its matching rooms the read model answered for (PP-SEARCH-S02). */
    static int totalAvailable(Collection<RoomOffer> offers) {
        return offers.stream()
            .filter(offer -> offer.availableQuantity() != null)
            .mapToInt(RoomOffer::availableQuantity)
            .sum();
    }
}
