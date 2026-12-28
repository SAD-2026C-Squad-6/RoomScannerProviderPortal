package shrinejar.roomscanner_bookingservice.inventory.helper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceCalculatorTest {

    @ParameterizedTest
    @CsvSource({
        "5100000, 10, 510000",
        "1005, 10, 101",    // 100.5 cents
        "1004, 10, 100",    // 100.4 cents
        "1, 50, 1",
        "0, 50, 0"})
    void theDiscountIsRoundedHalfUpToTheCent(long subtotal, int percentOff, long discount) {
        assertThat(PriceCalculator.discount(subtotal, percentOff)).isEqualTo(discount);
    }
}
