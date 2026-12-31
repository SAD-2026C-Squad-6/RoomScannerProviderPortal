package shrinejar.roomscanner_bookingservice.readmodel;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.readmodel.model.RoomSnapshot;

/**
 * Keeps Redis up to date with the rooms of every shard. The numbers there are only for showing: a quote and a booking
 * always count again in the database. Both copies of Booking write, which does no harm: the same version of a room
 * always has the same numbers, and an older one never replaces a newer one.
 */
@Component
@ConditionalOnProperty("app.read-model.writer-enabled")
class ReadModelWriter {

    private static final Logger log = LoggerFactory.getLogger(ReadModelWriter.class);
    private static final int BATCH_SIZE = 100;

    private final ReadModelRepository readModelRepository;
    private final ReadModelStore readModelStore;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;
    private final Clock clock;
    // The shards whose rooms all have to be written again. At the start that is every shard
    private final Set<Short> toRewrite = ConcurrentHashMap.newKeySet();
    private final Set<Short> failing = ConcurrentHashMap.newKeySet();

    ReadModelWriter(
        ReadModelRepository readModelRepository,
        ReadModelStore readModelStore,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers,
        Clock clock
    ) {
        this.readModelRepository = readModelRepository;
        this.readModelStore = readModelStore;
        this.shardTransactionManagers = shardTransactionManagers;
        this.clock = clock;
        toRewrite.addAll(readModelRepository.getShardIds());
    }

    /** Adds the new month once one has ended, and brings back keys that Redis has lost. */
    @Scheduled(cron = "0 5 0 * * *", zone = "UTC")
    void rewriteAll() {
        toRewrite.addAll(readModelRepository.getShardIds());
    }

    @Scheduled(fixedDelayString = "${app.read-model.write-delay-ms}")
    void writeChanges() {
        for (short shardId : readModelRepository.getShardIds()) {
            try {
                if (toRewrite.contains(shardId)) {
                    readModelRepository.markAllUnpublished(shardId);
                    toRewrite.remove(shardId);
                }
                while (writeBatch(shardId) == BATCH_SIZE) {
                    // More rooms are waiting
                }
                if (failing.remove(shardId)) {
                    log.info("The prices and free rooms of shard {} are written to Redis again", shardId);
                }
            } catch (DataAccessException | TransactionException ex) {
                // Redis or this shard is down. Logged once, not at every try; the rooms stay marked until it works
                if (failing.add(shardId)) {
                    log.warn("Could not write the prices and free rooms of shard {} to Redis, will keep trying: {}", shardId, ex.toString());
                }
            }
        }
    }

    private int writeBatch(short shardId) {
        Batch batch = readBatch(shardId);
        int behindRedis = 0;
        for (RoomSnapshot room : batch.rooms()) {
            OptionalLong newerVersion = readModelStore.write(room, batch.held().getOrDefault(room.roomId(), Map.of()), batch.asOf());
            if (newerVersion.isEmpty()) {
                readModelRepository.markPublished(shardId, room.roomId(), room.version());
            } else if (readModelRepository.raiseVersionAbove(shardId, room.roomId(), newerVersion.getAsLong())) {
                behindRedis++;
            }
            // Otherwise the other copy of Booking has just written a newer version of the room
        }
        if (behindRedis > 0) {
            log.warn("Shard {} was behind Redis for {} rooms, as after restoring a backup. They are written again", shardId, behindRedis);
        }
        return batch.rooms().size();
    }

    private record Batch(List<RoomSnapshot> rooms, Map<UUID, Map<LocalDate, Integer>> held, Instant asOf) {}

    // Both reads see the database at the same moment, so the held nights belong to exactly that version of the room
    private Batch readBatch(short shardId) {
        TransactionTemplate oneMoment = new TransactionTemplate(shardTransactionManagers.get(shardId));
        oneMoment.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        oneMoment.setReadOnly(true);
        return oneMoment.execute(status -> {
            Instant now = clock.instant();
            List<RoomSnapshot> rooms = readModelRepository.findUnpublished(shardId, BATCH_SIZE);
            if (rooms.isEmpty()) {
                return new Batch(rooms, Map.of(), now);
            }
            // The first of the month where the day starts last, so no room's month is cut off
            LocalDate from = LocalDate.ofInstant(now, ZoneOffset.ofHours(-12)).withDayOfMonth(1);
            return new Batch(rooms,
                readModelRepository.findHeld(shardId, rooms.stream().map(RoomSnapshot::roomId).toList(), from), now);
        });
    }
}
