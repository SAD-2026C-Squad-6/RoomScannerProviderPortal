package shrinejar.roomscanner_bookingservice.outcome;

import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;

/**
 * Tells the Customer Portal what became of one of its orders. Call it inside the transaction, on the same shard, of the
 * change itself, so CP is told only if the change is saved. The message is then sent until CP confirms it.
 */
public interface OutcomeExternalApi {

    void record(short shardId, BookingOutcome outcome);
}
