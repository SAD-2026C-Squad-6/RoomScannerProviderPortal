package shrinejar.roomscanner_bookingservice.booking;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.room.RoomClosedEvent;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;

/** Ends bookings that hold rooms: the rooms are free again and the Customer Portal is told. */
@Service
class CancellationService {

    private static final Logger log = LoggerFactory.getLogger(CancellationService.class);
    private static final String ROOM_ARCHIVED = "The room was archived before this request was answered.";

    private final BookingRepository bookingRepository;
    private final InventoryExternalApi inventoryExternalApi;
    private final OutcomeExternalApi outcomeExternalApi;
    private final Clock clock;

    CancellationService(
        BookingRepository bookingRepository,
        InventoryExternalApi inventoryExternalApi,
        OutcomeExternalApi outcomeExternalApi,
        Clock clock
    ) {
        this.bookingRepository = bookingRepository;
        this.inventoryExternalApi = inventoryExternalApi;
        this.outcomeExternalApi = outcomeExternalApi;
        this.clock = clock;
    }

    /** Declines the requests still waiting for the room. Confirmed stays are kept: the guests are expected. */
    @EventListener
    void declineWaiting(RoomClosedEvent event) {
        for (BookingModel booking : bookingRepository.lockWaiting(event.shardId(), event.roomId())) {
            cancel(event.shardId(), booking, CancelledBy.SYSTEM, ROOM_ARCHIVED);
        }
    }

    // Inside the caller's transaction, with the room and the booking locked in that order
    private void cancel(short shardId, BookingModel booking, CancelledBy cancelledBy, String reason) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int version = bookingRepository.cancel(shardId, booking.bookingId(), cancelledBy, reason, now);
        inventoryExternalApi.release(shardId, booking.roomId(), booking.checkIn(), booking.checkOut(), booking.roomQuantity());
        outcomeExternalApi.record(shardId, new BookingOutcome(booking.providerId(), booking.bookingId(), booking.cpOrderId(), version,
            BookingStatus.CANCELLED, cancelledBy.partnerName(), null, booking.paymentReference(), now));
        log.info("Booking {} cancelled by {}", booking.bookingId(), cancelledBy);
    }
}
