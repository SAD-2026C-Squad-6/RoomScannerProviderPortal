package shrinejar.roomscanner_catalogueservice.readmodel.dto;

import java.time.LocalDate;
import java.util.List;

/** The nights of a stay: from checkIn to the night before checkOut, in the property's calendar. */
public record Stay(LocalDate checkIn, LocalDate checkOut) {

    public Stay {
        if (checkIn == null || checkOut == null || !checkOut.isAfter(checkIn)) {
            throw new IllegalArgumentException("checkOut must be after checkIn");
        }
    }

    public List<LocalDate> nights() {
        return checkIn.datesUntil(checkOut).toList();
    }
}
