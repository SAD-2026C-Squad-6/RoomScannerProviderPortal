package shrinejar.roomscanner_bookingservice.shared.helper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** The date where a room is. Its stays start and end by that date, whatever the date is anywhere else. */
public final class RoomDate {

    private RoomDate() {}

    /** @param timeZone the room's, e.g. Australia/Sydney */
    public static LocalDate at(Instant now, String timeZone) {
        return LocalDate.ofInstant(now, ZoneId.of(timeZone));
    }

    /** Whether the first day of a stay has begun. It does at midnight where the room is, not at the hour of check-in. */
    public static boolean hasStarted(LocalDate checkIn, Instant now, String timeZone) {
        return !at(now, timeZone).isBefore(checkIn);
    }
}
