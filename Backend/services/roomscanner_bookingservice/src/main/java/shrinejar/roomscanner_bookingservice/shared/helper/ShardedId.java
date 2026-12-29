package shrinejar.roomscanner_bookingservice.shared.helper;

import java.util.UUID;

/**
 * An ID that says where it is saved: the provider's bucket and a UUID, e.g. 17-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f.
 * The Customer Portal sends such an ID back without the provider's, and it still leads to the right shard.
 */
public record ShardedId(int bucket, UUID id) {

    public ShardedId {
        ShardRouter.getShardOfBucket(bucket);   // refuses a bucket that does not exist
    }

    public static ShardedId of(UUID providerId, UUID id) {
        return new ShardedId(ShardRouter.getBucket(providerId), id);
    }

    /**
     * Reads one from text. Spring calls it for an ID in a path.
     *
     * @throws IllegalArgumentException when the text is not such an ID
     */
    public static ShardedId valueOf(String text) {
        String[] parts = text.split("-", 2);
        if (parts.length == 2) {
            ShardedId read = new ShardedId(Integer.parseInt(parts[0]), UUID.fromString(parts[1]));
            // Both parsers also take other spellings, such as +17 or a UUID without its zeros
            if (read.toString().equalsIgnoreCase(text)) {
                return read;
            }
        }
        throw new IllegalArgumentException("Not a bucket and a UUID");
    }

    public short shardId() {
        return ShardRouter.getShardOfBucket(bucket);
    }

    @Override
    public String toString() {
        return bucket + "-" + id;
    }
}
