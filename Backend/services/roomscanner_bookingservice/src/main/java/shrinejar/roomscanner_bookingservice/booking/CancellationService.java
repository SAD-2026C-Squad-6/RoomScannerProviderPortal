package shrinejar.roomscanner_bookingservice.booking;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.room.RoomClosedEvent;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;
import shrinejar.roomscanner_bookingservice.shared.helper.RoomDate;

/** Ends bookings that hold rooms: the rooms are free again and the Customer Portal is told. */
@Service
class CancellationService {

    private static final Logger log = LoggerFactory.getLogger(CancellationService.class);
    private static final String ROOM_ARCHIVED = "The room was archived before this request was answered.";

    private final BookingRepository bookingRepository;
    private final RoomExternalApi roomExternalApi;
    private final InventoryExternalApi inventoryExternalApi;
    private final OutcomeExternalApi outcomeExternalApi;
    private final Clock clock;

    CancellationService(
        BookingRepository bookingRepository,
        RoomExternalApi roomExternalApi,
        InventoryExternalApi inventoryExternalApi,
        OutcomeExternalApi outcomeExternalApi,
        Clock clock
    ) {
        this.bookingRepository = bookingRepository;
        this.roomExternalApi = roomExternalApi;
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

    /**
     * Declines a request that is still waiting, or cancels a confirmed stay before its first day. Call it inside a
     * transaction on the shard.
     *
     * @param reason the receptionist's own note, or null. CP has no field for it
     * @return false when the booking can no longer be cancelled. Then nothing is changed
     */
    boolean cancelForProvider(short shardId, UUID bookingId, String reason) {
        LockedStay stay = lock(shardId, bookingId);
        BookingStatus status = stay.booking().status();
        if (status != BookingStatus.PENDING_APPROVAL && (status != BookingStatus.CONFIRMED || stay.started())) {
            return false;
        }
        cancel(shardId, stay.booking(), CancelledBy.PROVIDER, reason);
        return true;
    }

    private record LockedStay(BookingModel booking, boolean started) {}

    // The room first, like a new order and a closing room do: freeing nights changes the room too, and two who lock in
    // another order would wait for each other
    private LockedStay lock(short shardId, UUID bookingId) {
        BookingModel found = bookingRepository.find(shardId, bookingId).orElseThrow();
        RoomModel room = roomExternalApi.lock(shardId, found.providerId(), found.roomId()).orElseThrow();
        BookingModel booking = bookingRepository.lock(shardId, bookingId);   // it may have changed before the lock
        return new LockedStay(booking, RoomDate.hasStarted(booking.checkIn(), clock.instant(), room.timeZone()));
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
