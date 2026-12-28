package shrinejar.roomscanner_bookingservice.shared.helper;

import java.util.UUID;

/**
 * Picks the Booking shard from the provider's ID, so everything of one provider is in one database.
 * It only takes a UUID on purpose: the hashCode of the same ID as text is a different number.
 * Never change the rule once real data is saved, or that data would be looked for in the wrong database.
 */
public final class ShardRouter {

    private static final int BUCKETS = 64;
    private static final int BUCKETS_PER_SHARD = 32;

    private ShardRouter() {}

    // Buckets 0-31 are on shard 0 and 32-63 on shard 1
    public static short getDestinationShard(UUID providerId) {
        // floorMod, not %, because a hashCode can be negative
        int bucket = Math.floorMod(providerId.hashCode(), BUCKETS);
        return (short) (bucket / BUCKETS_PER_SHARD);
    }
}
