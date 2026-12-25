package shrinejar.roomscanner_bookingservice.shard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ShardsTest {

	@Test
	void bucketIsCrc32OfTheLowerCaseIdModulo64() {
		// expected values computed independently: Python zlib.crc32(id.lower()) % 64
		assertThat(Shards.bucketOf("3f2b8c1e-5d7a-4e2b-9c1d-0a6b7e8f9012")).isEqualTo(53);
		assertThat(Shards.bucketOf(" 3F2B8C1E-5D7A-4E2B-9C1D-0A6B7E8F9012 ")).isEqualTo(53);
		assertThat(Shards.bucketOf("provider-a")).isEqualTo(10);
		assertThat(Shards.bucketOf("provider-b")).isEqualTo(48);
	}

	@Test
	void buckets0To31AreOnShard0And32To63OnShard1() {
		assertThat(Shards.shardOfBucket(0)).isZero();
		assertThat(Shards.shardOfBucket(31)).isZero();
		assertThat(Shards.shardOfBucket(32)).isEqualTo(1);
		assertThat(Shards.shardOfBucket(63)).isEqualTo(1);
		assertThat(Shards.shardOf("provider-a")).isZero();
		assertThat(Shards.shardOf("provider-b")).isEqualTo(1);
	}

	@Test
	void aChoiceIsUndoneAfterTheWorkEvenWhenNested() {
		Shards.on(1, () -> {
			assertThat(Shards.current()).isEqualTo(1);
			Shards.on(0, () -> assertThat(Shards.current()).isZero());
			assertThat(Shards.current()).isEqualTo(1);
		});
		assertThat(Shards.current()).isNull();
		assertThatThrownBy(() -> Shards.use(2)).isInstanceOf(IllegalArgumentException.class);
	}
}
