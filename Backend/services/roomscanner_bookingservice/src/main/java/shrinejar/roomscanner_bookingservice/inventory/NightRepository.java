package shrinejar.roomscanner_bookingservice.inventory;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** How many of a room are held on each night. A night without a row has none. */
@Repository
class NightRepository {

    private final Map<Short, JdbcClient> shardClients;

    NightRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    // The number on the busiest night of a stay
    int findMostHeld(short shardId, UUID roomId, LocalDate checkIn, LocalDate checkOut) {
        return shardClients.get(shardId)
            .sql("""
                SELECT COALESCE(MAX(held), 0) FROM room_night
                WHERE room_id = :roomId AND night >= :checkIn AND night < :checkOut
                """)
            .param("roomId", roomId)
            .param("checkIn", checkIn)
            .param("checkOut", checkOut)
            .query(Integer.class)
            .single();
    }

    // The number on the busiest night from this one on
    int findMostHeldFrom(short shardId, UUID roomId, LocalDate from) {
        return shardClients.get(shardId)
            .sql("SELECT COALESCE(MAX(held), 0) FROM room_night WHERE room_id = :roomId AND night >= :from")
            .param("roomId", roomId)
            .param("from", from)
            .query(Integer.class)
            .single();
    }

    void hold(short shardId, UUID roomId, LocalDate checkIn, LocalDate checkOut, int quantity) {
        shardClients.get(shardId)
            .sql("""
                INSERT INTO room_night (room_id, night, held)
                SELECT :roomId, CAST(night AS date), :quantity
                FROM generate_series(CAST(:checkIn AS date), CAST(:checkOut AS date) - 1, INTERVAL '1 day') AS night
                ON CONFLICT (room_id, night) DO UPDATE SET held = room_night.held + excluded.held
                """)
            .param("roomId", roomId)
            .param("checkIn", checkIn)
            .param("checkOut", checkOut)
            .param("quantity", quantity)
            .update();
    }

    void release(short shardId, UUID roomId, LocalDate checkIn, LocalDate checkOut, int quantity) {
        shardClients.get(shardId)
            .sql("""
                UPDATE room_night SET held = held - :quantity
                WHERE room_id = :roomId AND night >= :checkIn AND night < :checkOut
                """)
            .param("quantity", quantity)
            .param("roomId", roomId)
            .param("checkIn", checkIn)
            .param("checkOut", checkOut)
            .update();
    }
}
