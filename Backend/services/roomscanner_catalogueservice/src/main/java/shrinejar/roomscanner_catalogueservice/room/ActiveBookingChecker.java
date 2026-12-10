package shrinejar.roomscanner_catalogueservice.room;

import java.util.UUID;

/**
 * Asks whether a room still has bookings that block deleting it (PP-ROOM-S04 "booking-related
 * restrictions"). The Booking and Payment Service owns bookings, so the real implementation will ask it;
 * which bookings count as active (pending/confirmed with a stay not yet over) is agreed with its owner.
 */
interface ActiveBookingChecker {

    boolean hasActiveBookings(UUID roomId);
}
