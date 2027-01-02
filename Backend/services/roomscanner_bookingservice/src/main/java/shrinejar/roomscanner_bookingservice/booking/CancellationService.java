package shrinejar.roomscanner_bookingservice.booking;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.booking.model.CancelledBookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.partner.PartnerError;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.payout.PayoutExternalApi;
import shrinejar.roomscanner_bookingservice.room.RoomClosedEvent;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.CancelledBy;
import shrinejar.roomscanner_bookingservice.shared.helper.RoomDate;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;

/**
 * Ends bookings that hold rooms: the rooms are free again, the guest's payment goes back, and the Customer Portal is told
 * or gets it as its reply.
 */
@Service
class CancellationService {

    private static final Logger log = LoggerFactory.getLogger(CancellationService.class);
    private static final String ROOM_ARCHIVED = "The room was archived before this request was answered.";

    private final BookingRepository bookingRepository;
    private final RoomExternalApi roomExternalApi;
    private final InventoryExternalApi inventoryExternalApi;
    private final OutcomeExternalApi outcomeExternalApi;
    private final PayoutExternalApi payoutExternalApi;
    private final Clock clock;

    CancellationService(
        BookingRepository bookingRepository,
        RoomExternalApi roomExternalApi,
        InventoryExternalApi inventoryExternalApi,
        OutcomeExternalApi outcomeExternalApi,
        PayoutExternalApi payoutExternalApi,
        Clock clock
    ) {
        this.bookingRepository = bookingRepository;
        this.roomExternalApi = roomExternalApi;
        this.inventoryExternalApi = inventoryExternalApi;
        this.outcomeExternalApi = outcomeExternalApi;
        this.payoutExternalApi = payoutExternalApi;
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
        LockedStay stay = lock(shardId, bookingRepository.find(shardId, bookingId).orElseThrow());
        BookingStatus status = stay.booking().status();
        if (status != BookingStatus.PENDING_APPROVAL && (status != BookingStatus.CONFIRMED || stay.started())) {
            return false;
        }
        cancel(shardId, stay.booking(), CancelledBy.PROVIDER, reason);
        return true;
    }

    /**
     * Cancels a booking for its customer, who can do so until its first day starts. The reply to the request tells CP, so
     * no other message is sent. One that is already cancelled, by either side, stays as it is: the customer has what they
     * asked for. Call it inside a transaction on the shard.
     *
     * @param reason the customer's own note, or null
     * @throws PartnerException NOT_FOUND unless it is this customer's booking of this order, CANCELLATION_CLOSED when it
     *     is too late. Then nothing is changed
     */
    CancelledBookingModel cancelForCustomer(short shardId, ShardedId bookingRef, String cpOrderId, String customerId, String reason) {
        BookingModel found = bookingRepository.find(shardId, bookingRef.id())
            .filter(booking -> ShardedId.of(booking.providerId(), booking.bookingId()).equals(bookingRef))
            .filter(booking -> booking.status() != BookingStatus.REJECTED)   // CP never got a reference for it
            .filter(booking -> booking.cpOrderId().equals(cpOrderId) && booking.guestId().equalsIgnoreCase(customerId))
            .orElseThrow(PartnerException::unknownBooking);
        LockedStay stay = lock(shardId, found);
        if (stay.booking().status() != BookingStatus.CANCELLED) {
            if (stay.started()) {
                throw new PartnerException(PartnerError.CANCELLATION_CLOSED, "The booking can no longer be cancelled");
            }
            cancel(shardId, stay.booking(), CancelledBy.CUSTOMER, reason);
        }
        return bookingRepository.findCancelled(shardId, bookingRef.id());
    }

    private record LockedStay(BookingModel booking, boolean started) {}

    // The room first, like a new order and a closing room do: freeing nights changes the room too, and two who lock in
    // another order would wait for each other
    private LockedStay lock(short shardId, BookingModel found) {
        RoomModel room = roomExternalApi.lock(shardId, found.providerId(), found.roomId()).orElseThrow();
        BookingModel booking = bookingRepository.lock(shardId, found.bookingId());   // it may have changed before the lock
        return new LockedStay(booking, RoomDate.hasStarted(booking.checkIn(), clock.instant(), room.timeZone()));
    }

    // Inside the caller's transaction, with the room and the booking locked in that order
    private void cancel(short shardId, BookingModel booking, CancelledBy cancelledBy, String reason) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int version = bookingRepository.cancel(shardId, booking.bookingId(), cancelledBy, reason, now);
        inventoryExternalApi.release(shardId, booking.roomId(), booking.checkIn(), booking.checkOut(), booking.roomQuantity());
        if (cancelledBy == CancelledBy.CUSTOMER) {
            // The reply tells CP both, with this version
            payoutExternalApi.giveBack(shardId, booking.bookingId());
        } else {
            outcomeExternalApi.record(shardId, new BookingOutcome(booking.providerId(), booking.bookingId(), booking.cpOrderId(), version,
                BookingStatus.CANCELLED, cancelledBy.partnerName(), null, booking.paymentReference(), now));
            payoutExternalApi.giveBackAndTell(shardId, booking.bookingId());
        }
        log.info("Booking {} cancelled by {}", booking.bookingId(), cancelledBy);
    }
}
