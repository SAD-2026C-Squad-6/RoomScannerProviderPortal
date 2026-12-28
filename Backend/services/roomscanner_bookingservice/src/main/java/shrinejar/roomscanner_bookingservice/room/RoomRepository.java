package shrinejar.roomscanner_bookingservice.room;

import java.sql.Types;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.room.dto.RoomCreatedMessage;

@Repository
class RoomRepository {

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
}
