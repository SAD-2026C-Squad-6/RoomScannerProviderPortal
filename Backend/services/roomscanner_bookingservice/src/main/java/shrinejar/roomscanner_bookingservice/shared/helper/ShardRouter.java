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

    public static short getDestinationShard(UUID providerId) {
        return getShardOfBucket(getBucket(providerId));
    }

    /** From 0 to 63. IDs we give to the Customer Portal carry it (see ShardedId). */
    public static int getBucket(UUID providerId) {
        // floorMod, not %, because a hashCode can be negative
        return Math.floorMod(providerId.hashCode(), BUCKETS);
    }

    // Buckets 0-31 are on shard 0 and 32-63 on shard 1
    public static short getShardOfBucket(int bucket) {
        if (bucket < 0 || bucket >= BUCKETS) {
            throw new IllegalArgumentException("No bucket " + bucket);
        }
        return (short) (bucket / BUCKETS_PER_SHARD);
    }
}
