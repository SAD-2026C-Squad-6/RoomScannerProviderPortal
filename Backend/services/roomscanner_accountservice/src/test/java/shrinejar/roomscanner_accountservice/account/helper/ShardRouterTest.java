package shrinejar.roomscanner_accountservice.account.helper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ShardRouterTest {

    @ParameterizedTest
    @CsvSource({"VN, 1", "AU, 2", "TH, 0", "US, 0"})
    void countryDecidesTheShard(String country, short shard) {
        assertThat(ShardRouter.getDestinationShard(country)).isEqualTo(shard);
    }
}
