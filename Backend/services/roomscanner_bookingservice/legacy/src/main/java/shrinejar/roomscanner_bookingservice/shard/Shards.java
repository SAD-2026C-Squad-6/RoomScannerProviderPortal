package shrinejar.roomscanner_bookingservice.shard;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import java.util.zip.CRC32;

import org.slf4j.Logger;

/**
 * Booking's shard rule (report 4.4): bucket = hash(providerId) mod 64; buckets 0-31 live on shard 0 and 32-63 on
 * shard 1. The hash is CRC32 of the lower-case ID, so any language gets the same bucket. Fixed buckets let a later
 * change move some of them to a new shard by editing {@link #shardOfBucket} and copying their rows.
 * <p>
 * The shard is picked per thread, and the database connection is taken when a transaction starts, so choose it
 * before calling a {@code @Transactional} method, never inside one.
 */
public final class Shards {

	public static final int BUCKETS = 64;
	public static final int COUNT = 2;

	private static final ThreadLocal<Integer> CURRENT = new ThreadLocal<>();

	private Shards() {}

	public static int bucketOf(String providerId) {
		var crc = new CRC32();
		crc.update(providerId.strip().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
		return (int) (crc.getValue() % BUCKETS);
	}

	public static int shardOfBucket(int bucket) {
		return bucket < BUCKETS / 2 ? 0 : 1;
	}

	public static int shardOf(String providerId) {
		return shardOfBucket(bucketOf(providerId));
	}

	/** Chooses the shard until close(), then restores the previous choice. */
	public static Scope use(int shard) {
		if (shard < 0 || shard >= COUNT) throw new IllegalArgumentException("No Booking shard " + shard);
		Integer previous = CURRENT.get();
		CURRENT.set(shard);
		return () -> {
			if (previous == null) CURRENT.remove();
			else CURRENT.set(previous);
		};
	}

	public static <T> T on(int shard, Supplier<T> work) {
		try (var scope = use(shard)) {
			return work.get();
		}
	}

	public static void on(int shard, Runnable work) {
		try (var scope = use(shard)) {
			work.run();
		}
	}

	/** Runs the work on the provider's shard. */
	public static void forProvider(String providerId, Runnable work) {
		on(shardOf(providerId), work);
	}

	public static <T> T forProvider(String providerId, Supplier<T> work) {
		return on(shardOf(providerId), work);
	}

	/** Runs a timed job on every shard; a shard that is down is skipped, so the others keep working. */
	public static void eachShard(Logger log, String job, IntConsumer work) {
		for (int shard = 0; shard < COUNT; shard++) {
			int s = shard;
			try {
				on(s, () -> work.accept(s));
			} catch (RuntimeException e) {
				log.warn("{} skipped booking shard {}: {}", job, s, e.getMessage());
			}
		}
	}

	static Integer current() {
		return CURRENT.get();
	}

	/** A shard choice that is undone on close; no checked exception. */
	public interface Scope extends AutoCloseable {
		@Override
		void close();
	}
}
