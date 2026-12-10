package shrinejar.roomscanner_catalogueservice.room;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * TEMPORARY: always answers "no active bookings" until the Booking and Payment Service offers a check.
 * Replace this class with one that asks Booking (a Kafka request/reply, since services talk through
 * Kafka per BE-U02) once its owner agrees the message.
 */
@Component
class StubActiveBookingChecker implements ActiveBookingChecker {

    private static final Logger log = LoggerFactory.getLogger(StubActiveBookingChecker.class);

    @Override
    public boolean hasActiveBookings(UUID roomId) {
        log.warn("Active-booking check for room {} is stubbed and always returns false", roomId);
        return false;
    }
}
