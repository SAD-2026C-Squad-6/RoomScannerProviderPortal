package shrinejar.roomscanner_bookingservice.room;

import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_bookingservice.room.model.RoomModel;

/** The rooms on sale, for the features that price and book them. */
public interface RoomExternalApi {

    Optional<RoomModel> find(short shardId, UUID providerId, UUID roomId);

    /**
     * The same, and nobody else can lock or change the room until the caller's transaction ends. Lock a room before
     * counting its free rooms, so two guests cannot both get the last one.
     */
    Optional<RoomModel> lock(short shardId, UUID providerId, UUID roomId);
}
