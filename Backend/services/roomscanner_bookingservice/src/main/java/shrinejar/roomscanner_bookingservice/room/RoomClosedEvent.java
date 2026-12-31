package shrinejar.roomscanner_bookingservice.room;

import java.util.UUID;

/**
 * Tells the other packages of this service that a room was just taken off sale. A method with @EventListener gets it
 * at once, inside the transaction that closes the room: if it fails, the room stays on sale and Kafka tries again.
 */
public record RoomClosedEvent(short shardId, UUID roomId) {}
