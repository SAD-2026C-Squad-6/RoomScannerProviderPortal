package shrinejar.roomscanner_bookingservice.booking.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The answer to booking.eligibility.get, as the contract with CP has it (SharedDocumentation, part 6c). CP refuses the
 * review when a field is missing, so every field is always sent.
 *
 * @param providerId the provider the review will be about
 * @param eligibleFrom the first day of the stay, in timeZone
 * @param reason null when eligible
 */
public record ReviewEligibility(
    String bookingRef,
    String customerId,
    UUID providerId,
    boolean eligible,
    LocalDate eligibleFrom,
    String timeZone,
    Reason reason,
    Instant checkedAt) {

    public enum Reason { NOT_OWNER, BOOKING_CANCELLED, NOT_CONFIRMED, STAY_NOT_STARTED }
}
