package shrinejar.roomscanner_catalogueservice.room;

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

import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;

@Repository
class RoomRepository {

    // Rooms that are not archived (DRAFT, ACTIVE, ARCHIVE_PENDING); archived rooms live in archived_room_listing
    private static final String SELECT_ROOM = """
        SELECT ri.room_id, ri.branch_id, ri.provider_id, rl.name, rl.room_type, rl.capacity, rl.status,
               rl.draft_reason, rl.archive_request_id, rl.archive_attempts, rl.version
        FROM room_listing rl
        JOIN room_identity ri ON ri.room_id = rl.room_id
        """;

    private final JdbcClient catalogueDBClient;

    RoomRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    // A new room: its permanent identity plus a DRAFT listing (C3)
    void insert(RoomModel room) {
        catalogueDBClient
            .sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (:roomId, :branchId, :providerId)")
            .param("roomId", room.roomId())
            .param("branchId", room.branchId())
            .param("providerId", room.providerId())
            .update();

        catalogueDBClient
            .sql("""
                INSERT INTO room_listing (room_id, name, room_type, capacity, status)
                VALUES (:roomId, :name, :roomType, :capacity, 'DRAFT')
                """)
            .param("roomId", room.roomId())
            .param("name", room.name())
            .param("roomType", room.roomType())
            .param("capacity", room.capacity())
            .update();
    }

    Optional<RoomModel> findById(UUID roomId) {
        return catalogueDBClient
            .sql(SELECT_ROOM + " WHERE ri.room_id = :roomId")
            .param("roomId", roomId)
            .query(RoomModel.class)
            .optional();
    }

    // Locks the listing row until the transaction ends, so edits, archive and Booking's replies take turns
    Optional<RoomModel> lockById(UUID roomId) {
        return catalogueDBClient
            .sql(SELECT_ROOM + " WHERE ri.room_id = :roomId FOR UPDATE OF rl")
            .param("roomId", roomId)
            .query(RoomModel.class)
            .optional();
    }

    List<RoomModel> findByBranch(UUID branchId) {
        return catalogueDBClient
            .sql(SELECT_ROOM + " WHERE ri.branch_id = :branchId ORDER BY rl.name, ri.room_id")
            .param("branchId", branchId)
            .query(RoomModel.class)
            .list();
    }

    // An archived room, read only by its id (opened from a booking that references it)
    Optional<RoomView> findArchived(UUID roomId, UUID providerId) {
        return catalogueDBClient
            .sql("""
                SELECT a.room_id, ri.branch_id, a.name, a.room_type, a.capacity, a.archived_at
                FROM archived_room_listing a
                JOIN room_identity ri ON ri.room_id = a.room_id
                WHERE a.room_id = :roomId AND ri.provider_id = :providerId
                """)
            .param("roomId", roomId)
            .param("providerId", providerId)
            .query((rs, rowNum) -> new RoomView(
                rs.getObject("room_id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("name"),
                rs.getString("room_type"), rs.getInt("capacity"), RoomStatus.ARCHIVED, null, 0, List.of(), List.of(),
                null, rs.getObject("archived_at", OffsetDateTime.class)))
            .optional();
    }

    // C4: content fields only; raises the version
    void updateContent(UUID roomId, String name, String roomType, int capacity) {
        catalogueDBClient
            .sql("""
                UPDATE room_listing
                SET name = :name, room_type = :roomType, capacity = :capacity, version = version + 1, updated_at = now()
                WHERE room_id = :roomId
                """)
            .param("roomId", roomId)
            .param("name", name)
            .param("roomType", roomType)
            .param("capacity", capacity)
            .update();
    }

    void bumpVersion(UUID roomId) {
        catalogueDBClient
            .sql("UPDATE room_listing SET version = version + 1, updated_at = now() WHERE room_id = :roomId")
            .param("roomId", roomId)
            .update();
    }

    void replaceAmenities(UUID roomId, Collection<String> amenityCodes) {
        catalogueDBClient
            .sql("DELETE FROM room_amenity WHERE room_id = :roomId")
            .param("roomId", roomId)
            .update();
        for (String code : amenityCodes) {
            catalogueDBClient
                .sql("INSERT INTO room_amenity (room_id, amenity_code) VALUES (:roomId, :code)")
                .param("roomId", roomId)
                .param("code", code)
                .update();
        }
    }

    // Amenity codes per room, for one or many rooms in a single query
    Map<UUID, List<String>> findAmenities(Collection<UUID> roomIds) {
        Map<UUID, List<String>> amenities = new LinkedHashMap<>();
        if (roomIds.isEmpty()) {
            return amenities;
        }
        catalogueDBClient
            .sql("SELECT room_id, amenity_code FROM room_amenity WHERE room_id IN (:roomIds) ORDER BY amenity_code")
            .param("roomIds", roomIds)
            .query((rs, rowNum) -> {
                amenities.computeIfAbsent(rs.getObject("room_id", UUID.class), id -> new ArrayList<>())
                    .add(rs.getString("amenity_code"));
                return null;
            })
            .list();
        return amenities;
    }

    // ---------- Lifecycle ----------

    // C7 step 2: the room leaves search at once and waits for Booking's room.closed
    void requestArchive(UUID roomId, UUID requestId) {
        catalogueDBClient
            .sql("""
                UPDATE room_listing
                SET status = 'ARCHIVE_PENDING', archive_request_id = :requestId, archive_requested_at = now(),
                    archive_attempts = 0, version = version + 1, updated_at = now()
                WHERE room_id = :roomId AND status = 'ACTIVE'
                """)
            .param("roomId", roomId)
            .param("requestId", requestId)
            .update();
    }

    // B2: accepted. Only a DRAFT room changes, so a repeated room.sellable does nothing
    boolean activate(UUID roomId) {
        return catalogueDBClient
            .sql("""
                UPDATE room_listing SET status = 'ACTIVE', draft_reason = NULL, version = version + 1, updated_at = now()
                WHERE room_id = :roomId AND status = 'DRAFT'
                """)
            .param("roomId", roomId)
            .update() == 1;
    }

    // B2: refused. The room stays DRAFT and keeps Booking's reason for the provider
    boolean refuse(UUID roomId, String reason) {
        return catalogueDBClient
            .sql("""
                UPDATE room_listing SET draft_reason = :reason, version = version + 1, updated_at = now()
                WHERE room_id = :roomId AND status = 'DRAFT'
                """)
            .param("roomId", roomId)
            .param("reason", reason)
            .update() == 1;
    }

    /**
     * B3: moves the listing to the archive in one statement, only when the room is ARCHIVE_PENDING with this
     * open request, so a stale or repeated room.closed changes nothing. Identity, amenities and images stay.
     */
    Optional<OffsetDateTime> archive(UUID roomId, UUID requestId, OffsetDateTime closedAt) {
        return catalogueDBClient
            .sql("""
                WITH moved AS (
                    DELETE FROM room_listing
                    WHERE room_id = :roomId AND status = 'ARCHIVE_PENDING' AND archive_request_id = :requestId
                    RETURNING room_id, name, room_type, capacity
                )
                INSERT INTO archived_room_listing (room_id, name, room_type, capacity, archived_at)
                SELECT room_id, name, room_type, capacity, :closedAt FROM moved
                RETURNING archived_at
                """)
            .param("roomId", roomId)
            .param("requestId", requestId)
            .param("closedAt", closedAt)
            .query(OffsetDateTime.class)
            .optional();
    }

    // ---------- For other modules ----------

    Map<UUID, Integer> countActiveByBranch(UUID providerId) {
        Map<UUID, Integer> counts = new LinkedHashMap<>();
        catalogueDBClient
            .sql("""
                SELECT ri.branch_id, count(*) AS active_rooms
                FROM room_listing rl JOIN room_identity ri ON ri.room_id = rl.room_id
                WHERE ri.provider_id = :providerId AND rl.status = 'ACTIVE'
                GROUP BY ri.branch_id
                """)
            .param("providerId", providerId)
            .query((rs, rowNum) -> counts.put(rs.getObject("branch_id", UUID.class), rs.getInt("active_rooms")))
            .list();
        return counts;
    }

    // Any room ever created in the branch, active or archived (room identities are never deleted)
    boolean branchHasRooms(UUID branchId) {
        return catalogueDBClient
            .sql("SELECT EXISTS (SELECT 1 FROM room_identity WHERE branch_id = :branchId)")
            .param("branchId", branchId)
            .query(Boolean.class)
            .single();
    }
}
