package shrinejar.roomscanner_catalogueservice.room;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.room.dto.ArchivedRoomView;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;

@Repository
class RoomRepository {

    // Active listings only: archived rooms live in archived_room_listing and never appear here
    private static final String SELECT_ROOM = """
        SELECT ri.room_id, ri.branch_id, rl.package_id, rl.name, rl.room_type, rl.nightly_rate,
               rl.currency, rl.capacity, rl.base_quantity, rl.status, rl.updated_at
        FROM room_listing rl
        JOIN room_identity ri ON ri.room_id = rl.room_id
        """;

    private final JdbcClient catalogueDBClient;

    RoomRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    void insert(RoomModel room) {
        catalogueDBClient
            .sql("INSERT INTO room_identity (room_id, branch_id) VALUES (:roomId, :branchId)")
            .param("roomId", room.roomId())
            .param("branchId", room.branchId())
            .update();

        catalogueDBClient
            .sql("""
                INSERT INTO room_listing (room_id, package_id, name, room_type, nightly_rate, currency,
                                          capacity, base_quantity, status)
                VALUES (:roomId, :packageId, :name, :roomType, :nightlyRate, :currency,
                        :capacity, :baseQuantity, :status)
                """)
            .param("roomId", room.roomId())
            .param("packageId", room.packageId())
            .param("name", room.name())
            .param("roomType", room.roomType())
            .param("nightlyRate", room.nightlyRate())
            .param("currency", room.currency())
            .param("capacity", room.capacity())
            .param("baseQuantity", room.baseQuantity())
            .param("status", room.status())
            .update();
    }

    void update(RoomModel room) {
        catalogueDBClient
            .sql("""
                UPDATE room_listing
                SET name = :name, room_type = :roomType, nightly_rate = :nightlyRate, currency = :currency,
                    capacity = :capacity, base_quantity = :baseQuantity, status = :status, updated_at = now()
                WHERE room_id = :roomId
                """)
            .param("roomId", room.roomId())
            .param("name", room.name())
            .param("roomType", room.roomType())
            .param("nightlyRate", room.nightlyRate())
            .param("currency", room.currency())
            .param("capacity", room.capacity())
            .param("baseQuantity", room.baseQuantity())
            .param("status", room.status())
            .update();
    }

    // Marks the listing as changed, so events carry a newer sourceUpdatedAt (e.g. after an amenity change)
    void touch(UUID roomId) {
        catalogueDBClient
            .sql("UPDATE room_listing SET updated_at = now() WHERE room_id = :roomId")
            .param("roomId", roomId)
            .update();
    }

    /**
     * PP-ROOM-S04: moves the active listing into archived_room_listing in one statement, so the room is
     * never in both tables or in neither. room_identity, amenities and images stay, keeping every reference.
     * Returns the archive time, or empty when the room was not active (already archived or missing).
     */
    Optional<OffsetDateTime> archive(UUID roomId) {
        return catalogueDBClient
            .sql("""
                WITH moved AS (
                    DELETE FROM room_listing WHERE room_id = :roomId
                    RETURNING room_id, package_id, name, room_type, nightly_rate, currency, capacity, base_quantity
                )
                INSERT INTO archived_room_listing (room_id, package_id, name, room_type, nightly_rate, currency,
                                                   capacity, base_quantity)
                SELECT room_id, package_id, name, room_type, nightly_rate, currency, capacity, base_quantity
                FROM moved
                RETURNING archived_at
                """)
            .param("roomId", roomId)
            .query(OffsetDateTime.class)
            .optional();
    }

    List<ArchivedRoomView> findArchivedByBranch(UUID branchId) {
        return catalogueDBClient
            .sql("""
                SELECT a.room_id, ri.branch_id, a.name, a.room_type, a.nightly_rate, a.currency, a.capacity,
                       a.base_quantity, a.package_id, a.archived_at
                FROM archived_room_listing a
                JOIN room_identity ri ON ri.room_id = a.room_id
                WHERE ri.branch_id = :branchId
                ORDER BY a.archived_at DESC
                """)
            .param("branchId", branchId)
            .query(ArchivedRoomView.class)
            .list();
    }

    // Sets or clears (null) the room's discount package
    void setPackage(UUID roomId, UUID packageId) {
        catalogueDBClient
            .sql("UPDATE room_listing SET package_id = :packageId, updated_at = now() WHERE room_id = :roomId")
            .param("roomId", roomId)
            .param("packageId", packageId, Types.OTHER)
            .update();
    }

    List<UUID> findIdsByPackage(UUID packageId) {
        return catalogueDBClient
            .sql("SELECT room_id FROM room_listing WHERE package_id = :packageId")
            .param("packageId", packageId)
            .query(UUID.class)
            .list();
    }

    Optional<RoomModel> findById(UUID roomId) {
        return catalogueDBClient
            .sql(SELECT_ROOM + " WHERE ri.room_id = :roomId")
            .param("roomId", roomId)
            .query(RoomModel.class)
            .optional();
    }

    List<RoomModel> findByBranch(UUID branchId) {
        return catalogueDBClient
            .sql(SELECT_ROOM + " WHERE ri.branch_id = :branchId ORDER BY rl.name")
            .param("branchId", branchId)
            .query(RoomModel.class)
            .list();
    }

    void replaceAmenities(UUID roomId, Collection<String> amenityCodes) {
        catalogueDBClient
            .sql("DELETE FROM room_amenity WHERE room_id = :roomId")
            .param("roomId", roomId)
            .update();
        for (String code : amenityCodes) {
            addAmenity(roomId, code);
        }
    }

    void addAmenity(UUID roomId, String amenityCode) {
        catalogueDBClient
            .sql("""
                INSERT INTO room_amenity (room_id, amenity_code) VALUES (:roomId, :code)
                ON CONFLICT DO NOTHING
                """)
            .param("roomId", roomId)
            .param("code", amenityCode)
            .update();
    }

    void removeAmenity(UUID roomId, String amenityCode) {
        catalogueDBClient
            .sql("DELETE FROM room_amenity WHERE room_id = :roomId AND amenity_code = :code")
            .param("roomId", roomId)
            .param("code", amenityCode)
            .update();
    }

    // Amenity codes per room, for one or many rooms in a single query
    Map<UUID, List<String>> findAmenities(Collection<UUID> roomIds) {
        Map<UUID, List<String>> amenities = new LinkedHashMap<>();
        if (roomIds.isEmpty()) {
            return amenities;
        }
        catalogueDBClient
            .sql("""
                SELECT room_id, amenity_code FROM room_amenity
                WHERE room_id IN (:roomIds)
                ORDER BY amenity_code
                """)
            .param("roomIds", roomIds)
            .query((rs, rowNum) -> {
                amenities.computeIfAbsent(rs.getObject("room_id", UUID.class), id -> new ArrayList<>())
                    .add(rs.getString("amenity_code"));
                return null;
            })
            .list();
        return amenities;
    }
}
