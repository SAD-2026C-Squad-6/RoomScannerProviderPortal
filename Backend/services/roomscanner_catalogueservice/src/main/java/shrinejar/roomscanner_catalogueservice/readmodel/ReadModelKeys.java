package shrinejar.roomscanner_catalogueservice.readmodel;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/**
 * The read model's key format (development guide, "Data"), version 1:
 * <ul>
 * <li>{@code price:v1:{roomId}}: a JSON string, the room's SellableSnapshot plus its version.</li>
 * <li>{@code avail:v1:{roomId}:{yyyy-mm}}: a hash, one field per night of that month ("2027-01-15") holding the
 * number of rooms still free that night.</li>
 * </ul>
 * A format change adds v2 keys beside these, so readers move over when they are ready.
 */
final class ReadModelKeys {

    private ReadModelKeys() {}

    static String price(UUID roomId) {
        return "price:v1:" + roomId;
    }

    static String availability(UUID roomId, YearMonth month) {
        return "avail:v1:" + roomId + ":" + month;
    }

    static String night(LocalDate night) {
        return night.toString();
    }
}
