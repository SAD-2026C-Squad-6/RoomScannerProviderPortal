package shrinejar.roomscanner_bookingservice.booking;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.partner.PartnerError;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.payout.PayoutExternalApi;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.enums.RejectReason;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.RoomDate;

@Service
class BookingService implements BookingInternalApi {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final BookingRepository bookingRepository;
    private final InventoryExternalApi inventoryExternalApi;
    private final RoomExternalApi roomExternalApi;
    private final OutcomeExternalApi outcomeExternalApi;
    private final PayoutExternalApi payoutExternalApi;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;

    private final Clock clock;

    BookingService(
        BookingRepository bookingRepository,
        InventoryExternalApi inventoryExternalApi,
        RoomExternalApi roomExternalApi,
        OutcomeExternalApi outcomeExternalApi,
        PayoutExternalApi payoutExternalApi,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers,
        Clock clock
    ) {
        this.bookingRepository = bookingRepository;
        this.inventoryExternalApi = inventoryExternalApi;
        this.roomExternalApi = roomExternalApi;
        this.outcomeExternalApi = outcomeExternalApi;
        this.payoutExternalApi = payoutExternalApi;
        this.shardTransactionManagers = shardTransactionManagers;
        this.clock = clock;
    }

    @Override
    public BookingModel create(short shardId, BookingOrder order) {
        return new TransactionTemplate(shardTransactionManagers.get(shardId)).execute(status -> {
            QuoteModel quote = inventoryExternalApi.findQuote(shardId, order.providerId(), order.quoteId())
                .orElseThrow(() -> new PartnerException(PartnerError.NOT_FOUND, "This provider gave no such quote"));
            // Locked before anything is checked, so orders for one room are handled one after the other
            RoomModel room = roomExternalApi.lock(shardId, quote.providerId(), quote.roomId()).orElseThrow();

            return bookingRepository.findByCpOrderId(shardId, order.cpOrderId())
                .or(() -> bookingRepository.findByPaymentReference(shardId, order.providerId(), order.paymentReference()))
                .map(booked -> checkSameOrder(booked, order))
                .orElseGet(() -> book(shardId, order, quote, room));
        });
    }

    private static BookingModel checkSameOrder(BookingModel booked, BookingOrder order) {
        boolean sameId = booked.cpOrderId().equals(order.cpOrderId());
        if (!sameId || !booked.paymentReference().equals(order.paymentReference()) || !booked.quoteId().equals(order.quoteId())) {
            throw new PartnerException(new PartnerError(PartnerError.INVALID_REQUEST, "The order is not valid",
                List.of(new PartnerError.Detail(sameId ? "cpOrderId" : "paymentReference", "Was already used for another order"))));
        }
        return booked;
    }

    private BookingModel book(short shardId, BookingOrder order, QuoteModel quote, RoomModel room) {
        RejectReason rejectReason = findRejectReason(shardId, order, quote, room);
        if (rejectReason == null
            && !inventoryExternalApi.hold(shardId, room, quote.checkIn(), quote.checkOut(), quote.roomQuantity())) {
            rejectReason = RejectReason.SOLD_OUT;
        }

        BookingModel booking = new BookingModel(UUID.randomUUID(), quote.providerId(), quote.roomId(), room.branchId(),
            quote.quoteId(), quote.checkIn(), quote.checkOut(), quote.roomQuantity(), quote.adults(), quote.children(),
            quote.premium(), quote.nightlyRate(), quote.packageId(), quote.packageName(), quote.discountAmount(),
            quote.totalAmount(), quote.currency(), order.guestId(), order.guestName(), order.cpOrderId(),
            order.paymentReference(), order.paid().amount(), order.paid().currency(),
            rejectReason == null ? BookingStatus.PENDING_APPROVAL : BookingStatus.REJECTED, rejectReason);
        bookingRepository.insert(shardId, booking);
        if (rejectReason != null) {
            // The first thing CP is told of this order, without a booking: it gets no reference for a rejected one
            outcomeExternalApi.record(shardId, new BookingOutcome(booking.providerId(), null, booking.cpOrderId(), 1,
                BookingStatus.REJECTED, null, rejectReason.partnerName(), booking.paymentReference(), OffsetDateTime.now(clock)));
            payoutExternalApi.giveBackAndTell(shardId, booking.bookingId());
        }
        log.info("Booking {} for room {}: {} {}", booking.bookingId(), booking.roomId(), booking.status(),
            rejectReason == null ? "" : rejectReason);
        return booking;
    }

    // Null when nothing speaks against the order, apart from the rooms still being free
    private RejectReason findRejectReason(short shardId, BookingOrder order, QuoteModel quote, RoomModel room) {
        if (bookingRepository.isQuoteBooked(shardId, quote.quoteId())) {
            return RejectReason.QUOTE_USED;
        }
        if (order.orderedAt().isAfter(quote.expiresAt())) {
            return RejectReason.QUOTE_EXPIRED;
        }
        // Today, not orderedAt: an order sent in time can still be read after the stay
        if (!quote.checkOut().isAfter(RoomDate.at(clock.instant(), room.timeZone()))) {
            return RejectReason.STAY_OVER;
        }
        if (order.paid().amount() != quote.totalAmount() || !quote.currency().equals(order.paid().currency())) {
            return RejectReason.WRONG_AMOUNT;
        }
        if (room.status() == RoomStatus.CLOSED) {
            return RejectReason.OFF_SALE;
        }
        return null;
    }
}
