package shrinejar.roomscanner_bookingservice.room;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_bookingservice.room.dto.RoomArchiveRequestedMessage;
import shrinejar.roomscanner_bookingservice.room.dto.RoomClosedMessage;
import shrinejar.roomscanner_bookingservice.room.dto.RoomCreatedMessage;
import shrinejar.roomscanner_bookingservice.room.dto.RoomSellableMessage;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;

@Service
class RoomService implements RoomExternalApi {

    private static final Logger log = LoggerFactory.getLogger(RoomService.class);

    private static final String CURRENCY = "USD";   // every room is sold in USD

    private final RoomRepository roomRepository;
    private final OutboxExternalApi outboxExternalApi;
    private final ApplicationEventPublisher eventPublisher;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;
    private final Clock clock;

    RoomService(
        RoomRepository roomRepository,
        OutboxExternalApi outboxExternalApi,
        ApplicationEventPublisher eventPublisher,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers,
        Clock clock
    ) {
        this.roomRepository = roomRepository;
        this.outboxExternalApi = outboxExternalApi;
        this.eventPublisher = eventPublisher;
        this.shardTransactionManagers = shardTransactionManagers;
        this.clock = clock;
    }

    /**
     * Saves the room and the answer to the Catalogue in one transaction, so there is never one without the other.
     * A repeated message keeps the room that is already saved and is answered again, in case the first answer was lost.
     */
    void putOnSale(short shardId, RoomCreatedMessage event) {
        String refusal = findRefusal(event);

        boolean saved = new TransactionTemplate(shardTransactionManagers.get(shardId)).execute(status -> {
            boolean isNew = refusal == null && roomRepository.insertIfNew(shardId, event);
            outboxExternalApi.record(shardId, Topics.ROOM_SELLABLE, event.roomId().toString(),
                new RoomSellableMessage(event.roomId(), refusal == null, refusal));
            return isNew;
        });

        if (refusal != null) {
            log.info("Room {} refused: {}", event.roomId(), refusal);
        } else {
            log.info("Room {} {} on shard {}", event.roomId(), saved ? "put on sale" : "was already saved", shardId);
        }
    }

    /**
     * Takes the room off sale for good and answers the Catalogue, in one transaction. A repeated request finds the
     * room closed and only gets the answer again, in case the first one was lost.
     */
    void close(short shardId, RoomArchiveRequestedMessage event) {
        new TransactionTemplate(shardTransactionManagers.get(shardId)).executeWithoutResult(status -> {
            OffsetDateTime now = OffsetDateTime.now(clock);
            if (roomRepository.closeIfOnSale(shardId, event.providerId(), event.roomId(), now)) {
                eventPublisher.publishEvent(new RoomClosedEvent(shardId, event.roomId()));
                log.info("Room {} closed", event.roomId());
            }
            // A room Booking never had is not on sale either. Without an answer it could never be archived
            OffsetDateTime closedAt = roomRepository.findClosedAt(shardId, event.providerId(), event.roomId()).orElse(now);
            outboxExternalApi.record(shardId, Topics.ROOM_CLOSED, event.roomId().toString(),
                new RoomClosedMessage(event.roomId(), event.requestId(), closedAt));
        });
    }

    @Override
    public Optional<RoomModel> find(short shardId, UUID providerId, UUID roomId) {
        return roomRepository.find(shardId, providerId, roomId);
    }

    @Override
    public Optional<RoomModel> lock(short shardId, UUID providerId, UUID roomId) {
        return roomRepository.findForUpdate(shardId, providerId, roomId);
    }

    @Override
    public List<RoomModel> findOnSale(short shardId, UUID providerId) {
        return roomRepository.findOnSale(shardId, providerId);
    }

    @Override
    public void setPackage(short shardId, UUID roomId, UUID packageId) {
        roomRepository.updatePackage(shardId, roomId, packageId);
    }

    @Override
    public void takeOffPackage(short shardId, UUID providerId, UUID packageId) {
        roomRepository.clearPackage(shardId, providerId, packageId);
    }

    @Override
    public void setQuantity(short shardId, UUID roomId, int quantity) {
        roomRepository.updateQuantity(shardId, roomId, quantity);
    }

    // Why the room cannot be sold, in words for the provider, or null when it can. The Catalogue checks these too
    private static String findRefusal(RoomCreatedMessage event) {
        if (event.nightlyPrice() < 0) {
            return "The price per night cannot be below 0.";
        }
        if (!CURRENCY.equals(event.currency())) {
            return "The price must be in " + CURRENCY + ".";
        }
        if (event.startingQuantity() < 1) {
            return "There must be at least 1 of this room to sell.";
        }
        return null;
    }
}
