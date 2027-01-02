package shrinejar.roomscanner_bookingservice.inventory;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.inventory.dto.QuantityRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.SellableResponse;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.helper.PriceCalculator;
import shrinejar.roomscanner_bookingservice.inventory.model.DiscountPackageModel;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.partner.PartnerError;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.FieldErrorsException;
import shrinejar.roomscanner_bookingservice.shared.RefusalException;
import shrinejar.roomscanner_bookingservice.shared.dto.FieldError;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;
import shrinejar.roomscanner_bookingservice.shared.helper.RoomDate;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;

@Service
class InventoryService implements InventoryInternalApi, InventoryExternalApi {

    private static final Duration QUOTE_VALID_FOR = Duration.ofMinutes(15);
    private static final int QUANTITY_MAX = 1000;   // the Catalogue's limit for a new room

    private final RoomExternalApi roomExternalApi;
    private final NightRepository nightRepository;
    private final QuoteRepository quoteRepository;
    private final DiscountRepository discountRepository;
    private final Clock clock;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;

    InventoryService(
        RoomExternalApi roomExternalApi,
        NightRepository nightRepository,
        QuoteRepository quoteRepository,
        DiscountRepository discountRepository,
        Clock clock,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers
    ) {
        this.roomExternalApi = roomExternalApi;
        this.nightRepository = nightRepository;
        this.quoteRepository = quoteRepository;
        this.discountRepository = discountRepository;
        this.clock = clock;
        this.shardTransactionManagers = shardTransactionManagers;
    }

    @Override
    public QuoteModel createQuote(short shardId, StayRequest stay) {
        RoomModel room = roomExternalApi.find(shardId, stay.providerId(), stay.roomId())
            .filter(found -> found.status() == RoomStatus.ON_SALE)
            .orElseThrow(() -> new PartnerException(PartnerError.NOT_FOUND, "This provider has no such room on sale"));
        checkStay(stay, today(room));
        if (findFree(shardId, room, stay.checkIn(), stay.checkOut()) < stay.roomQuantity()) {
            throw new PartnerException(PartnerError.SOLD_OUT, "Not enough rooms are free on every night of the stay");
        }

        long nights = ChronoUnit.DAYS.between(stay.checkIn(), stay.checkOut());
        long subtotal = room.nightlyRate() * nights * stay.roomQuantity();
        DiscountPackageModel discountPackage = findDiscountPackage(shardId, room, stay.premium()).orElse(null);
        long discount = discountPackage == null ? 0 : PriceCalculator.discount(subtotal, discountPackage.percentOff());

        QuoteModel quote = new QuoteModel(UUID.randomUUID(), stay.providerId(), stay.roomId(), stay.checkIn(), stay.checkOut(),
            stay.roomQuantity(), stay.adults(), stay.children(), stay.premium(), room.nightlyRate(),
            discountPackage == null ? null : discountPackage.packageId(),
            discountPackage == null ? null : discountPackage.name(),
            discount, subtotal - discount, room.currency(), OffsetDateTime.now(clock).plus(QUOTE_VALID_FOR));
        quoteRepository.insert(shardId, quote);
        return quote;
    }

    @Override
    public Optional<QuoteModel> findQuote(short shardId, UUID providerId, UUID quoteId) {
        return quoteRepository.find(shardId, providerId, quoteId);
    }

    @Override
    public boolean hold(short shardId, RoomModel lockedRoom, LocalDate checkIn, LocalDate checkOut, int quantity) {
        if (findFree(shardId, lockedRoom, checkIn, checkOut) < quantity) {
            return false;
        }
        nightRepository.hold(shardId, lockedRoom.roomId(), checkIn, checkOut, quantity);
        return true;
    }

    @Override
    public void release(short shardId, UUID roomId, LocalDate checkIn, LocalDate checkOut, int quantity) {
        nightRepository.release(shardId, roomId, checkIn, checkOut, quantity);
    }

    @Override
    public SellableResponse changeQuantity(UUID providerId, UUID roomId, QuantityRequest request) {
        int quantity = checkQuantity(request.baseQuantity());
        short shardId = ShardRouter.getDestinationShard(providerId);

        return new TransactionTemplate(shardTransactionManagers.get(shardId)).execute(status -> {
            RoomModel room = roomExternalApi.lock(shardId, providerId, roomId)
                .orElseThrow(() -> RefusalException.notFound("Room"));
            if (room.status() == RoomStatus.CLOSED) {
                throw RefusalException.conflict("ROOM_CLOSED", "This room is no longer on sale.");
            }
            int held = nightRepository.findMostHeldFrom(shardId, roomId, today(room));
            if (quantity < held) {
                throw RefusalException.conflict("QUANTITY_BELOW_HELD",
                    "Guests already hold " + held + " of this room on one night. Enter " + held + " or more.");
            }
            roomExternalApi.setQuantity(shardId, roomId, quantity);
            return new SellableResponse(roomId, new Money(room.nightlyRate(), room.currency()), quantity);
        });
    }

    // The busiest night decides
    private int findFree(short shardId, RoomModel room, LocalDate checkIn, LocalDate checkOut) {
        return room.baseQuantity() - nightRepository.findMostHeld(shardId, room.roomId(), checkIn, checkOut);
    }

    // A package only benefits Premium guests (PP-DISCOUNT-S01). The room can name one that is cancelled or unknown,
    // because the Catalogue sends the package ID as the provider entered it
    private Optional<DiscountPackageModel> findDiscountPackage(short shardId, RoomModel room, boolean premium) {
        if (!premium || room.packageId() == null) {
            return Optional.empty();
        }
        return discountRepository.findRunning(shardId, room.providerId(), room.packageId());
    }

    private LocalDate today(RoomModel room) {
        return RoomDate.at(clock.instant(), room.timeZone());
    }

    private static void checkStay(StayRequest stay, LocalDate today) {
        List<PartnerError.Detail> details = new ArrayList<>();
        if (stay.checkIn().isBefore(today)) {
            details.add(new PartnerError.Detail("checkIn", "Must be today or later"));
        }
        if (!stay.checkOut().isAfter(stay.checkIn())) {
            details.add(new PartnerError.Detail("checkOut", "Must be after checkIn"));
        }
        if (stay.adults() < 1) {
            details.add(new PartnerError.Detail("adults", "Must be at least 1"));
        }
        if (stay.children() < 0) {
            details.add(new PartnerError.Detail("children", "Must be 0 or more"));
        }
        if (stay.roomQuantity() < 1 || stay.roomQuantity() > stay.adults() + stay.children()) {
            details.add(new PartnerError.Detail("roomQuantity", "Must be at least 1 and at most adults + children"));
        }
        if (!details.isEmpty()) {
            throw new PartnerException(new PartnerError(PartnerError.INVALID_REQUEST, "The stay is not valid", details));
        }
    }

    private static int checkQuantity(Integer quantity) {
        if (quantity == null) {
            throw FieldErrorsException.invalid(List.of(new FieldError("baseQuantity", "REQUIRED", "Required")));
        }
        if (quantity < 1 || quantity > QUANTITY_MAX) {
            throw FieldErrorsException.invalid(List.of(
                new FieldError("baseQuantity", "OUT_OF_RANGE", "Quantity must be between 1 and " + QUANTITY_MAX)));
        }
        return quantity;
    }
}
