package shrinejar.roomscanner_bookingservice.shared.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RoomDateTest {

    @Test
    void theSameMomentIsAnotherDateElsewhere() {
        Instant now = Instant.parse("2027-04-11T17:00:00Z");

        assertThat(RoomDate.at(now, "Asia/Ho_Chi_Minh")).isEqualTo("2027-04-12");
        assertThat(RoomDate.at(now, "America/Los_Angeles")).isEqualTo("2027-04-11");
    }

    @ParameterizedTest
    @CsvSource({
        // The last second before midnight where the room is, and midnight
        "2027-04-11T16:59:59Z, Asia/Ho_Chi_Minh, false",
        "2027-04-11T17:00:00Z, Asia/Ho_Chi_Minh, true",
        "2027-04-12T06:59:59Z, America/Los_Angeles, false",
        "2027-04-12T07:00:00Z, America/Los_Angeles, true",
        "2027-09-01T00:00:00Z, Asia/Ho_Chi_Minh, true"})
    void aStayStartsAtMidnightWhereTheRoomIs(Instant now, String timeZone, boolean started) {
        assertThat(RoomDate.hasStarted(LocalDate.of(2027, 4, 12), now, timeZone)).isEqualTo(started);
    }
}
