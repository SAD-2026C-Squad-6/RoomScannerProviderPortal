package shrinejar.roomscanner_catalogueservice.shared.event;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Payload of {@link Topics#ROOM_CHANGED}. Carries everything Booking's Room Copy needs to quote
 * and reserve. The package fields stay null until discount packages (CAT-8) are built.
 * Consumers ignore an event whose sourceUpdatedAt is older than the copy they hold.
 */
public record RoomChangedEvent(
    UUID roomId,
    UUID providerId,
    UUID branchId,
    String name,
    String roomType,
    long nightlyRate,
    String currency,
    int capacity,
    int baseQuantity,
    String status,
    List<String> amenities,
    UUID packageId,
    OffsetDateTime sourceUpdatedAt) {}
