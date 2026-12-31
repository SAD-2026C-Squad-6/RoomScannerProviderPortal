package shrinejar.roomscanner_bookingservice.readmodel;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.readmodel.model.RoomSnapshot;

/** Which rooms Redis does not have as they are now, and what to write for them. */
@Repository
class ReadModelRepository {

    private final Map<Short, JdbcClient> shardClients;

    ReadModelRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    Set<Short> getShardIds() {
        return shardClients.keySet();
    }

    // A room can name a package that is cancelled, unknown or another provider's: that is no discount
    List<RoomSnapshot> findUnpublished(short shardId, int limit) {
        return shardClients.get(shardId)
            .sql("""
                SELECT r.room_id, r.time_zone, r.nightly_rate, r.currency, r.base_quantity, r.status,
                       r.read_model_version AS version, p.package_id, p.name AS package_name, p.percent_off
                FROM room r
                LEFT JOIN discount_package p
                       ON p.package_id = r.package_id AND p.provider_id = r.provider_id AND p.cancelled_at IS NULL
                WHERE r.published_version < r.read_model_version
                ORDER BY r.room_id
                LIMIT :limit
                """)
            .param("limit", limit)
            .query(RoomSnapshot.class)
            .list();
    }

    /** How many of each room are held per night, from this night on. A night without a number has none. */
    Map<UUID, Map<LocalDate, Integer>> findHeld(short shardId, Collection<UUID> roomIds, LocalDate from) {
        Map<UUID, Map<LocalDate, Integer>> held = new HashMap<>();
        shardClients.get(shardId)
            .sql("SELECT room_id, night, held FROM room_night WHERE room_id IN (:roomIds) AND night >= :from")
            .param("roomIds", roomIds)
            .param("from", from)
            .query(row -> {
                held.computeIfAbsent(row.getObject("room_id", UUID.class), roomId -> new HashMap<>())
                    .put(row.getObject("night", LocalDate.class), row.getInt("held"));
            });
        return held;
    }

    void markPublished(short shardId, UUID roomId, long version) {
        shardClients.get(shardId)
            .sql("UPDATE room SET published_version = :version WHERE room_id = :roomId")
            .param("version", version)
            .param("roomId", roomId)
            .update();
    }

    /**
     * Puts the room's version above the one that Redis has, so that it is written again. Returns whether that was needed:
     * only a database that was restored or emptied can be behind Redis.
     */
    boolean raiseVersionAbove(short shardId, UUID roomId, long redisVersion) {
        return shardClients.get(shardId)
            .sql("UPDATE room SET read_model_version = :redisVersion + 1 WHERE room_id = :roomId AND read_model_version < :redisVersion")
            .param("redisVersion", redisVersion)
            .param("roomId", roomId)
            .update() == 1;
    }

    // A closed room was written once as closed, and the Catalogue does not read it any more
    void markAllUnpublished(short shardId) {
        shardClients.get(shardId).sql("UPDATE room SET published_version = 0 WHERE status = 'ON_SALE'").update();
    }
}
