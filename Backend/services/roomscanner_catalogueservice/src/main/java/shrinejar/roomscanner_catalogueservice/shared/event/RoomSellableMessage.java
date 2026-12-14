package shrinejar.roomscanner_catalogueservice.shared.event;

import java.util.UUID;

/** room.sellable from Booking and payment (B2): accepted makes a DRAFT room ACTIVE; refused keeps it DRAFT with the reason. */
public record RoomSellableMessage(
    UUID roomId,
    boolean accepted,
    String reason) {}
