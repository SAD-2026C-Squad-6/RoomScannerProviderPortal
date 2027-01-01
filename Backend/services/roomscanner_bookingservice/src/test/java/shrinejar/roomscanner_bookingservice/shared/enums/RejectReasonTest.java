package shrinejar.roomscanner_bookingservice.shared.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class RejectReasonTest {

    // CP refuses a message with any other reason
    @ParameterizedTest
    @EnumSource(RejectReason.class)
    void everyReasonHasOneOfTheContracts(RejectReason reason) {
        assertThat(reason.partnerName()).isIn("INSUFFICIENT_AVAILABILITY", "AMOUNT_MISMATCH", "QUOTE_EXPIRED");
    }

    @ParameterizedTest
    @CsvSource({"SOLD_OUT, INSUFFICIENT_AVAILABILITY", "WRONG_AMOUNT, AMOUNT_MISMATCH", "QUOTE_EXPIRED, QUOTE_EXPIRED"})
    void theContractsThreeCasesKeepTheirMeaning(RejectReason reason, String partnerName) {
        assertThat(reason.partnerName()).isEqualTo(partnerName);
    }
}
