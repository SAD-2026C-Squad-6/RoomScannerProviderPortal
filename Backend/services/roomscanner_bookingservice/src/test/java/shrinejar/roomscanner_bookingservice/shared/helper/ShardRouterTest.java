package shrinejar.roomscanner_bookingservice.shared.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ShardRouterTest {

    // The numbers behind the IDs: 12 (from a negative hashCode), 3, 48 and 52. If this test fails, the rule changed
    // and saved data would be looked for in the wrong database
    @ParameterizedTest
    @CsvSource({
        "3f2b8c1e-5d7a-4e2b-9c1d-0a6b7e8f9012, 0",
        "9daf4ec4-f022-5c60-857c-7075316d9512, 0",
        "e306d8d2-382e-4f81-b38e-9f89a058a6ea, 1",
        "7e9b81f4-2b89-4888-acc1-923a5d5261b2, 1"})
    void theProvidersIdDecidesTheShard(UUID providerId, short shard) {
        assertThat(ShardRouter.getDestinationShard(providerId)).isEqualTo(shard);
    }

    // Booking references and outcome IDs start with it, and CP keeps those
    @ParameterizedTest
    @CsvSource({
        "3f2b8c1e-5d7a-4e2b-9c1d-0a6b7e8f9012, 12",
        "9daf4ec4-f022-5c60-857c-7075316d9512, 3",
        "e306d8d2-382e-4f81-b38e-9f89a058a6ea, 48",
        "7e9b81f4-2b89-4888-acc1-923a5d5261b2, 52"})
    void theProvidersIdDecidesTheBucket(UUID providerId, int bucket) {
        assertThat(ShardRouter.getBucket(providerId)).isEqualTo(bucket);
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "31, 0", "32, 1", "63, 1", "64, 0"})
    void buckets0To31AreOnShard0And32To63OnShard1(long hashCode, short shard) {
        // The hashCode of a UUID with only small low bits is that number itself
        assertThat(ShardRouter.getDestinationShard(new UUID(0, hashCode))).isEqualTo(shard);
    }
}
