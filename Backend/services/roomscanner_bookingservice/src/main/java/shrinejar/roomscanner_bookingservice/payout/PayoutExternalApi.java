package shrinejar.roomscanner_bookingservice.payout;

import java.util.UUID;

/**
 * Sends a guest's whole payment back. Call it inside the transaction, on the same shard, of the change that ends the
 * booking, so the money goes back only if that change is saved. A job sends it soon after, and then tells the Customer
 * Portal how it went.
 */
public interface PayoutExternalApi {

    /** For a change whose reply already tells the Customer Portal that the money is on its way. */
    void giveBack(short shardId, UUID bookingId);

    /** Also tells the Customer Portal that the money is on its way. Record the change itself first: it has the earlier version. */
    void giveBackAndTell(short shardId, UUID bookingId);
}
