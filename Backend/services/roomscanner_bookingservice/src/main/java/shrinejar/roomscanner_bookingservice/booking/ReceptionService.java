package shrinejar.roomscanner_bookingservice.booking;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingCounts;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingDetail;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingFilter;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingSummary;
import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;
import shrinejar.roomscanner_bookingservice.booking.model.ReceivedBookingModel;
import shrinejar.roomscanner_bookingservice.outcome.OutcomeExternalApi;
import shrinejar.roomscanner_bookingservice.outcome.dto.BookingOutcome;
import shrinejar.roomscanner_bookingservice.shared.FieldErrorsException;
import shrinejar.roomscanner_bookingservice.shared.RefusalException;
import shrinejar.roomscanner_bookingservice.shared.dto.FieldError;
import shrinejar.roomscanner_bookingservice.shared.dto.Page;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import shrinejar.roomscanner_bookingservice.shared.paging.Cursor;

@Service
class ReceptionService implements ReceptionInternalApi {

    private static final Logger log = LoggerFactory.getLogger(ReceptionService.class);

    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 50;
    private static final int MAX_TERM_LENGTH = 100;
    private static final int MAX_REASON_LENGTH = 500;

    private final ReceptionRepository receptionRepository;
    private final CancellationService cancellationService;
    private final OutcomeExternalApi outcomeExternalApi;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;
    private final Clock clock;

    ReceptionService(
        ReceptionRepository receptionRepository,
        CancellationService cancellationService,
        OutcomeExternalApi outcomeExternalApi,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers,
        Clock clock
    ) {
        this.receptionRepository = receptionRepository;
        this.cancellationService = cancellationService;
        this.outcomeExternalApi = outcomeExternalApi;
        this.shardTransactionManagers = shardTransactionManagers;
        this.clock = clock;
    }

    @Override
    public Page<BookingSummary> list(UUID providerId, BookingFilter filter, String cursor, Integer limit) {
        if (limit != null && (limit < 1 || limit > MAX_LIMIT)) {
            throw invalid("limit", "Send a number from 1 to " + MAX_LIMIT + ".");
        }
        if (filter.term() != null && filter.term().length() > MAX_TERM_LENGTH) {
            throw invalid("q", "Send at most " + MAX_TERM_LENGTH + " characters.");
        }
        BookingSort sort = BookingSort.of(filter);
        int size = limit == null ? DEFAULT_LIMIT : limit;
        // One more than the page holds shows whether another page follows
        List<ReceivedBookingModel> found = receptionRepository.list(ShardRouter.getDestinationShard(providerId), providerId,
            now(), filter, sort, readCursor(cursor, sort), size + 1);
        List<ReceivedBookingModel> page = found.subList(0, Math.min(size, found.size()));
        return new Page<>(page.stream().map(BookingSummary::of).toList(),
            found.size() > size ? sort.cursorAt(page.getLast()).encode() : null);
    }

    @Override
    public BookingCounts count(UUID providerId, UUID branchId) {
        return receptionRepository.count(ShardRouter.getDestinationShard(providerId), providerId, now(), branchId);
    }

    @Override
    public BookingDetail get(UUID providerId, ShardedId bookingRef) {
        return BookingDetail.of(find(ShardRouter.getDestinationShard(providerId), providerId, bookingRef));
    }

    @Override
    public BookingDetail approve(UUID providerId, ShardedId bookingRef) {
        short shardId = ShardRouter.getDestinationShard(providerId);
        return change(shardId, providerId, bookingRef, booking -> {
            if (booking.status() != StayStatus.PENDING_APPROVAL) {
                throw stateChanged("This booking is no longer waiting for an answer.", booking);
            }
            OffsetDateTime decidedAt = now();
            int version = receptionRepository.confirm(shardId, booking.bookingId(), decidedAt);
            outcomeExternalApi.record(shardId, new BookingOutcome(providerId, booking.bookingId(), booking.cpOrderId(), version,
                BookingStatus.CONFIRMED, null, null, booking.paymentReference(), decidedAt));
            log.info("Booking {} approved", bookingRef);
        });
    }

    @Override
    public BookingDetail cancel(UUID providerId, ShardedId bookingRef, String reason) {
        String givenReason = readReason(reason);
        short shardId = ShardRouter.getDestinationShard(providerId);
        return new TransactionTemplate(shardTransactionManagers.get(shardId)).execute(status -> {
            find(shardId, providerId, bookingRef);   // another provider's booking is not found, and not locked either
            boolean cancelled = cancellationService.cancelForProvider(shardId, bookingRef.id(), givenReason);
            ReceivedBookingModel booking = find(shardId, providerId, bookingRef);
            if (!cancelled) {
                throw stateChanged("This booking can no longer be cancelled.", booking);
            }
            return BookingDetail.of(booking);
        });
    }

    @Override
    public BookingDetail archive(UUID providerId, ShardedId bookingRef) {
        short shardId = ShardRouter.getDestinationShard(providerId);
        return change(shardId, providerId, bookingRef, booking -> {
            if (booking.status() != StayStatus.COMPLETED && booking.status() != StayStatus.CANCELLED) {
                throw stateChanged("Only completed or cancelled bookings can be archived.", booking);
            }
            if (booking.archivedAt() == null) {
                receptionRepository.setArchivedAt(shardId, booking.bookingId(), now());
            }
        });
    }

    @Override
    public BookingDetail unarchive(UUID providerId, ShardedId bookingRef) {
        short shardId = ShardRouter.getDestinationShard(providerId);
        return change(shardId, providerId, bookingRef, booking -> receptionRepository.setArchivedAt(shardId, booking.bookingId(), null));
    }

    // The booking is locked first, so of two answers at the same moment the second one sees what the first one did
    private BookingDetail change(
        short shardId, UUID providerId, ShardedId bookingRef, Consumer<ReceivedBookingModel> change) {

        return new TransactionTemplate(shardTransactionManagers.get(shardId)).execute(status -> {
            receptionRepository.lock(shardId, providerId, bookingRef.id());
            change.accept(find(shardId, providerId, bookingRef));
            return BookingDetail.of(find(shardId, providerId, bookingRef));
        });
    }

    private ReceivedBookingModel find(short shardId, UUID providerId, ShardedId bookingRef) {
        return receptionRepository.find(shardId, providerId, now(), bookingRef.id())
            .filter(booking -> booking.bookingRef().equals(bookingRef))   // with another bucket it is not this booking's
            .orElseThrow(() -> RefusalException.notFound("Booking"));
    }

    private static String readReason(String text) {
        String reason = text == null ? "" : text.strip();
        if (reason.length() > MAX_REASON_LENGTH) {
            throw FieldErrorsException.invalid(List.of(
                new FieldError("reason", "INVALID_LENGTH", "Use " + MAX_REASON_LENGTH + " characters or fewer.")));
        }
        return reason.isEmpty() ? null : reason;
    }

    private static Cursor readCursor(String text, BookingSort sort) {
        if (text == null) {
            return null;
        }
        try {
            Cursor cursor = Cursor.decode(text);
            sort.parse(cursor);   // a cursor from another list has another kind of value
            return cursor;
        } catch (IllegalArgumentException | DateTimeException ex) {
            throw invalid("cursor", "Send the nextCursor of the page before, or leave it out.");
        }
    }

    // The booking goes along as it is now, so the website can show it without asking again
    private static RefusalException stateChanged(String detail, ReceivedBookingModel booking) {
        return RefusalException.conflict("BOOKING_STATE_CHANGED", detail, BookingDetail.of(booking));
    }

    private static FieldErrorsException invalid(String parameter, String message) {
        return FieldErrorsException.invalid(List.of(new FieldError(parameter, "INVALID", message)));
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}
