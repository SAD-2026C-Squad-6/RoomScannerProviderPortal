package shrinejar.roomscanner_bookingservice.room.dto;

import java.util.UUID;

/**
 * room.archive-requested from the Catalogue: a provider archives a room. The Catalogue sends it again, with the same
 * requestId, until it gets room.closed.
 */
public record RoomArchiveRequestedMessage(
    UUID roomId,
    UUID providerId,
    UUID requestId) {

    public static final String TYPE = "room.archive-requested";
}
