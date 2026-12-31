package shrinejar.roomscanner_bookingservice.room;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.room.dto.RoomCreatedMessage;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;

@Repository
class RoomRepository {

    private static final String SELECT_ROOM = """
        SELECT room_id, provider_id, branch_id, time_zone, nightly_rate, currency, base_quantity, package_id, status
        FROM room
        """;

    private final Map<Short, JdbcClient> shardClients;

    RoomRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    // Returns false when the room is already saved; the saved room is not changed
    boolean insertIfNew(short shardId, RoomCreatedMessage event) {
        int insertedRows = shardClients.get(shardId)
            .sql("""
                INSERT INTO room (room_id, provider_id, branch_id, time_zone, nightly_rate, currency,
                                  base_quantity, package_id, source_updated_at)
                VALUES (:roomId, :providerId, :branchId, :timeZone, :nightlyRate, :currency,
                        :baseQuantity, :packageId, :sourceUpdatedAt)
                ON CONFLICT (room_id) DO NOTHING
                """)
            .param("roomId", event.roomId())
            .param("providerId", event.providerId())
            .param("branchId", event.branchId())
            .param("timeZone", event.timeZone())
            .param("nightlyRate", event.nightlyPrice())
            .param("currency", event.currency())
            .param("baseQuantity", event.startingQuantity())
            // Null for a room without a package, so the SQL type is given explicitly
            .param("packageId", event.packageId(), Types.OTHER)
            .param("sourceUpdatedAt", event.occurredAt())
            .update();
        return insertedRows == 1;
    }

    Optional<RoomModel> find(short shardId, UUID providerId, UUID roomId) {
        return findRoom(shardId, SELECT_ROOM + "WHERE room_id = :roomId AND provider_id = :providerId", providerId, roomId);
    }

    Optional<RoomModel> findForUpdate(short shardId, UUID providerId, UUID roomId) {
        return findRoom(shardId, SELECT_ROOM + "WHERE room_id = :roomId AND provider_id = :providerId FOR UPDATE", providerId, roomId);
    }

    private Optional<RoomModel> findRoom(short shardId, String sql, UUID providerId, UUID roomId) {
        return shardClients.get(shardId)
            .sql(sql)
            .param("roomId", roomId)
            .param("providerId", providerId)
            .query(RoomModel.class)
            .optional();
    }

    void updateQuantity(short shardId, UUID roomId, int quantity) {
        shardClients.get(shardId)
            .sql("UPDATE room SET base_quantity = :quantity WHERE room_id = :roomId")
            .param("quantity", quantity)
            .param("roomId", roomId)
            .update();
    }

    // The oldest first
    List<RoomModel> findOnSale(short shardId, UUID providerId) {
        return shardClients.get(shardId)
            .sql(SELECT_ROOM + "WHERE provider_id = :providerId AND status = 'ON_SALE' ORDER BY created_at, room_id")
            .param("providerId", providerId)
            .query(RoomModel.class)
            .list();
    }

    void updatePackage(short shardId, UUID roomId, UUID packageId) {
        shardClients.get(shardId)
            .sql("UPDATE room SET package_id = :packageId WHERE room_id = :roomId")
            // Null takes the package off, so the SQL type is given explicitly
            .param("packageId", packageId, Types.OTHER)
            .param("roomId", roomId)
            .update();
    }

    /** Returns false when it was closed before, or is unknown. Waits for a booking that is just being made. */
    boolean closeIfOnSale(short shardId, UUID providerId, UUID roomId, OffsetDateTime closedAt) {
        return shardClients.get(shardId)
            .sql("""
                UPDATE room SET status = 'CLOSED', closed_at = :closedAt
                WHERE room_id = :roomId AND provider_id = :providerId AND status = 'ON_SALE'
                """)
            .param("closedAt", closedAt)
            .param("roomId", roomId)
            .param("providerId", providerId)
            .update() == 1;
    }

    Optional<OffsetDateTime> findClosedAt(short shardId, UUID providerId, UUID roomId) {
        return shardClients.get(shardId)
            .sql("SELECT closed_at FROM room WHERE room_id = :roomId AND provider_id = :providerId")
            .param("roomId", roomId)
            .param("providerId", providerId)
            .query(OffsetDateTime.class)
            .optional();
    }

    void clearPackage(short shardId, UUID providerId, UUID packageId) {
        shardClients.get(shardId)
            .sql("UPDATE room SET package_id = NULL WHERE provider_id = :providerId AND package_id = :packageId")
            .param("providerId", providerId)
            .param("packageId", packageId)
            .update();
    }
}
