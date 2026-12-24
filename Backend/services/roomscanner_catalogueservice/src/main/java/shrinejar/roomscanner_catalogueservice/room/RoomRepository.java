package shrinejar.roomscanner_catalogueservice.room;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.room.dto.ArchivedRoomView;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.model.PendingArchive;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;
import shrinejar.roomscanner_catalogueservice.shared.paging.PageRequest;

@Repository
class RoomRepository {

    // Rooms that are not archived (DRAFT, ACTIVE, ARCHIVE_PENDING); archived rooms live in archived_room_listing
    private static final String SELECT_ROOM = """
        SELECT ri.room_id, ri.branch_id, ri.provider_id, rl.name, rl.room_type, rl.capacity, rl.status,
               rl.draft_reason, rl.archive_request_id, rl.archive_attempts, rl.version,
               p.provider_type, ri.created_at, rl.updated_at
        FROM room_listing rl
        JOIN room_identity ri ON ri.room_id = rl.room_id
        LEFT JOIN provider_summary p ON p.provider_id = ri.provider_id
        """;

    private static final String SELECT_ARCHIVED = """
        SELECT a.room_id, ri.branch_id, a.name, a.room_type, a.capacity, a.archived_at,
               ARRAY(SELECT ra.amenity_code FROM room_amenity ra WHERE ra.room_id = a.room_id ORDER BY ra.amenity_code) AS amenities
        FROM archived_room_listing a
        JOIN room_identity ri ON ri.room_id = a.room_id
        """;

    private static final RowMapper<ArchivedRoomView> ARCHIVED_MAPPER = (rs, rowNum) -> new ArchivedRoomView(
        rs.getObject("room_id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("name"),
        rs.getString("room_type"), rs.getInt("capacity"), List.of((String[]) rs.getArray("amenities").getArray()),
        rs.getObject("archived_at", OffsetDateTime.class));

    private final JdbcClient catalogueDBClient;

    RoomRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    // A new room: its permanent identity plus a DRAFT listing (C3)
    void insert(UUID roomId, UUID branchId, UUID providerId, String name, String roomType, int capacity) {
        catalogueDBClient
            .sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (:roomId, :branchId, :providerId)")
            .param("roomId", roomId)
            .param("branchId", branchId)
            .param("providerId", providerId)
            .update();

        catalogueDBClient
            .sql("""
                INSERT INTO room_listing (room_id, name, room_type, capacity, status)
                VALUES (:roomId, :name, :roomType, :capacity, 'DRAFT')
                """)
            .param("roomId", roomId)
            .param("name", name)
            .param("roomType", roomType)
            .param("capacity", capacity)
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

    // Oldest first. A null branchId or status means any.
    List<RoomModel> findPage(UUID providerId, UUID branchId, RoomStatus status, PageRequest page) {
        return catalogueDBClient
            .sql(SELECT_ROOM + """
                WHERE ri.provider_id = :providerId
                  AND (CAST(:branchId AS uuid) IS NULL OR ri.branch_id = CAST(:branchId AS uuid))
                  AND (CAST(:status AS text) IS NULL OR rl.status = CAST(:status AS text))
                  AND (CAST(:afterId AS uuid) IS NULL
                       OR (ri.created_at, ri.room_id) > (CAST(:afterTime AS timestamptz), CAST(:afterId AS uuid)))
                ORDER BY ri.created_at, ri.room_id
                LIMIT :rows
                """)
            .param("providerId", providerId)
            .param("branchId", branchId)
            .param("status", status == null ? null : status.name())
            .param("afterTime", page.afterTime())
            .param("afterId", page.afterId())
            .param("rows", page.rowsToRead())
            .query(RoomModel.class)
            .list();
    }

    Optional<ArchivedRoomView> findArchived(UUID roomId, UUID providerId) {
        return catalogueDBClient
            .sql(SELECT_ARCHIVED + " WHERE a.room_id = :roomId AND ri.provider_id = :providerId")
            .param("roomId", roomId)
            .param("providerId", providerId)
            .query(ARCHIVED_MAPPER)
            .optional();
    }

    // Latest first
    List<ArchivedRoomView> findArchivedPage(UUID providerId, PageRequest page) {
        return catalogueDBClient
            .sql(SELECT_ARCHIVED + """
                WHERE ri.provider_id = :providerId
                  AND (CAST(:afterId AS uuid) IS NULL
                       OR (a.archived_at, a.room_id) < (CAST(:afterTime AS timestamptz), CAST(:afterId AS uuid)))
                ORDER BY a.archived_at DESC, a.room_id DESC
                LIMIT :rows
                """)
            .param("providerId", providerId)
            .param("afterTime", page.afterTime())
            .param("afterId", page.afterId())
            .param("rows", page.rowsToRead())
            .query(ARCHIVED_MAPPER)
            .list();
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

    int raiseVersion(UUID roomId) {
        return catalogueDBClient
            .sql("UPDATE room_listing SET version = version + 1, updated_at = now() WHERE room_id = :roomId RETURNING version")
            .param("roomId", roomId)
            .query(Integer.class)
            .single();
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
                    archive_attempts = 0, archive_last_sent_at = now(), archive_stuck_at = NULL,
                    version = version + 1, updated_at = now()
                WHERE room_id = :roomId AND status = 'ACTIVE'
                """)
            .param("roomId", roomId)
            .param("requestId", requestId)
            .update();
    }

    /**
     * B5: rooms that had every re-request and still no room.closed, marked so the alert is raised once. Returns
     * only the rooms marked now. "Wait" is counted from the last request, so the last re-request had its time.
     */
    List<PendingArchive> markStuck(int maxAttempts, Duration wait) {
        return catalogueDBClient
            .sql("""
                UPDATE room_listing rl SET archive_stuck_at = now()
                FROM room_identity ri
                WHERE ri.room_id = rl.room_id AND rl.status = 'ARCHIVE_PENDING' AND rl.archive_stuck_at IS NULL
                  AND rl.archive_attempts >= :maxAttempts AND rl.archive_last_sent_at <= now() - :waitSeconds * interval '1 second'
                RETURNING rl.room_id, ri.provider_id, rl.archive_request_id AS request_id,
                          rl.archive_requested_at AS requested_at, rl.archive_attempts AS attempts
                """)
            .param("maxAttempts", maxAttempts)
            .param("waitSeconds", wait.toSeconds())
            .query(PendingArchive.class)
            .list();
    }

    /**
     * B5: rooms due another request: every "wait" until maxAttempts, every "stuckWait" once stuck. Locked until
     * the caller's transaction ends and skipped by any other instance, so two instances never resend one room.
     */
    List<PendingArchive> lockDueResends(int maxAttempts, Duration wait, Duration stuckWait, int limit) {
        return catalogueDBClient
            .sql("""
                SELECT rl.room_id, ri.provider_id, rl.archive_request_id AS request_id,
                       rl.archive_requested_at AS requested_at, rl.archive_attempts AS attempts
                FROM room_listing rl JOIN room_identity ri ON ri.room_id = rl.room_id
                WHERE rl.status = 'ARCHIVE_PENDING'
                  AND ((rl.archive_attempts < :maxAttempts
                        AND rl.archive_last_sent_at <= now() - :waitSeconds * interval '1 second')
                    OR (rl.archive_stuck_at IS NOT NULL
                        AND rl.archive_last_sent_at <= now() - :stuckWaitSeconds * interval '1 second'))
                ORDER BY rl.archive_last_sent_at, rl.room_id
                LIMIT :limit
                FOR UPDATE OF rl SKIP LOCKED
                """)
            .param("maxAttempts", maxAttempts)
            .param("waitSeconds", wait.toSeconds())
            .param("stuckWaitSeconds", stuckWait.toSeconds())
            .param("limit", limit)
            .query(PendingArchive.class)
            .list();
    }

    // B5: one more request went out
    void markResent(UUID roomId) {
        catalogueDBClient
            .sql("""
                UPDATE room_listing SET archive_attempts = archive_attempts + 1, archive_last_sent_at = now()
                WHERE room_id = :roomId AND status = 'ARCHIVE_PENDING'
                """)
            .param("roomId", roomId)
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

    // Everything search results show about the rooms, in one query. Amenities in the order of the Amenity enum
    Map<UUID, RoomContent> findActiveContent(Collection<UUID> roomIds) {
        Map<UUID, RoomContent> rooms = new LinkedHashMap<>();
        if (roomIds.isEmpty()) {
            return rooms;
        }
        catalogueDBClient
            .sql("""
                SELECT rl.room_id, b.branch_id, b.name AS branch_name, b.address, c.city_id, c.name AS city_name,
                       rl.name, rl.room_type, rl.capacity,
                       ARRAY(SELECT ra.amenity_code FROM room_amenity ra WHERE ra.room_id = rl.room_id) AS amenities
                FROM room_listing rl
                JOIN room_identity ri ON ri.room_id = rl.room_id
                JOIN branch b ON b.branch_id = ri.branch_id
                JOIN city c ON c.city_id = b.city_id
                WHERE rl.status = 'ACTIVE' AND rl.room_id IN (:roomIds)
                """)
            .param("roomIds", roomIds)
            .query((rs, rowNum) -> {
                RoomContent room = new RoomContent(rs.getObject("room_id", UUID.class), rs.getObject("branch_id", UUID.class),
                    rs.getString("branch_name"), rs.getString("address"), rs.getString("city_id"), rs.getString("city_name"),
                    rs.getString("name"), RoomType.valueOf(rs.getString("room_type")), rs.getInt("capacity"),
                    Stream.of((String[]) rs.getArray("amenities").getArray()).map(Amenity::valueOf).sorted().toList());
                return rooms.put(room.roomId(), room);
            })
            .list();
        return rooms;
    }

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
