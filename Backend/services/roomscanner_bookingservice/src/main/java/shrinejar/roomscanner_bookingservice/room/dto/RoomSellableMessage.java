package shrinejar.roomscanner_bookingservice.room.dto;

import java.util.UUID;

/**
 * room.sellable, the answer to room.created. Accepted puts the room on sale in the Catalogue; refused keeps it a
 * draft and shows the reason to the provider.
 */
public record RoomSellableMessage(
    UUID roomId,
    boolean accepted,
    String reason) {}
