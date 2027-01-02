package shrinejar.roomscanner_bookingservice.shared.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ShardedIdTest {

    private static final UUID PROVIDER_ON_SHARD_1 = UUID.fromString("7e9b81f4-2b89-4888-acc1-923a5d5261b2");   // bucket 52
    private static final UUID ID = UUID.fromString("0f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f");

    @Test
    void startsWithTheProvidersBucketAndLeadsBackToItsShard() {
        ShardedId id = ShardedId.of(PROVIDER_ON_SHARD_1, ID);

        assertThat(id).hasToString("52-0f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f");
        assertThat(id.toString().length()).isLessThanOrEqualTo(64);   // the most the contract with CP allows
        assertThat(id.shardId()).isEqualTo(ShardRouter.getDestinationShard(PROVIDER_ON_SHARD_1)).isEqualTo((short) 1);
        assertThat(ShardedId.valueOf(id.toString())).isEqualTo(id);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "17", "-", "17-", "-17", "17-abc", "0f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f", "12345678-c4e1-4d2a-8b6f-0a1b2c3d4e5f",
        "64-0f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f", "-1-0f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f",
        "+1-0f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f", "01-0f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f", "1-1-1-1-1-1"
    })
    void anythingElseIsRefused(String text) {
        assertThatIllegalArgumentException().isThrownBy(() -> ShardedId.valueOf(text));
    }
}
