package shrinejar.roomscanner_catalogueservice.room;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;

/** Room information other modules may use (branch counts and city lock, image access checks, search results). */
public interface RoomExternalApi {

    /**
     * How the provider may treat a room: MISSING covers another provider's room too, so its existence is not
     * revealed; NOT_ACTIVE covers DRAFT, ARCHIVE_PENDING and archived rooms, which can be read but not changed.
     */
    enum RoomAccess { MISSING, NOT_ACTIVE, ACTIVE }

    RoomAccess accessFor(UUID roomId, UUID providerId);

    /**
     * Same answer, but also locks the room's row until the caller's transaction ends. Use it before changing
     * anything that belongs to the room, so the room cannot be archived or edited meanwhile (R8).
     */
    RoomAccess lockForChange(UUID roomId, UUID providerId);

    /** The room's version; empty when it is archived. */
    Optional<Integer> currentVersion(UUID roomId);

    /** Raises the version after a change to something that belongs to the room, and returns the new one. */
    int raiseVersion(UUID roomId);

    /** What search results show of these rooms. A room that is not ACTIVE is absent. */
    Map<UUID, RoomContent> activeRooms(Collection<UUID> roomIds);

    /** Number of ACTIVE rooms per branch of the provider; branches without any are absent. */
    Map<UUID, Integer> activeRoomCountsByBranch(UUID providerId);

    /** True when any room was ever created in the branch, active or archived. */
    boolean branchHasRooms(UUID branchId);
}
