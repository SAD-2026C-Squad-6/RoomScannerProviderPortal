package shrinejar.roomscanner_catalogueservice.room.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A room still waiting for Booking and payment's room.closed (B5): what a resend or the alert needs. */
public record PendingArchive(
    UUID roomId,
    UUID providerId,
    UUID requestId,
    OffsetDateTime requestedAt,
    int attempts) {}
