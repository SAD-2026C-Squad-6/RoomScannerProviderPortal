package shrinejar.roomscanner_catalogueservice.readmodel;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.SellableSnapshot;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionLog;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the Availability Read Model with one pipelined Redis round trip per call: GET price:v1 for each room and,
 * for a stay, HMGET of that stay's nights from each avail:v1 month key. Only reads, so the read-only Redis user
 * Booking and payment gives this service is enough. The numbers may lag Booking and payment's database; its own
 * check before reserving is what counts (S1, S2).
 */
@Service
class RedisReadModel implements ReadModelExternalApi {

    private static final Logger log = LoggerFactory.getLogger(RedisReadModel.class);

    private final StringRedisTemplate redis;
    private final JsonMapper jsonMapper;
    private final AttentionLog attentionLog;

    RedisReadModel(StringRedisTemplate redis, JsonMapper jsonMapper, AttentionLog attentionLog) {
        this.redis = redis;
        this.jsonMapper = jsonMapper;
        this.attentionLog = attentionLog;
    }

    /** One key to read: a price, or the nights of one month. */
    private record Read(UUID roomId, String key, List<LocalDate> nights) {}

    @Override
    public Map<UUID, RoomOffer> read(Collection<UUID> activeRoomIds, Stay stay) {
        List<UUID> roomIds = List.copyOf(new LinkedHashSet<>(activeRoomIds));
        Map<UUID, RoomOffer> offers = new LinkedHashMap<>();
        if (roomIds.isEmpty()) {
            return offers;
        }
        List<Read> reads = plan(roomIds, stay);
        List<Object> answers;
        try {
            answers = redis.executePipelined((RedisCallback<Object>) connection -> {
                reads.forEach(read -> send(connection, read));
                return null;
            });
        } catch (DataAccessException ex) {
            // A handled fault: the rooms still show, marked "check availability" (guide, "Availability")
            log.warn("Read model did not answer for {} rooms, showing them as check availability: {}", roomIds.size(), ex.toString());
            roomIds.forEach(roomId -> offers.put(roomId, RoomOffer.CHECK_AVAILABILITY));
            return offers;
        }

        Set<String> missingKeys = new TreeSet<>();
        Map<UUID, SellableSnapshot> prices = new LinkedHashMap<>();
        Map<UUID, Integer> lowestFree = new LinkedHashMap<>();
        Set<UUID> incomplete = new LinkedHashSet<>();
        for (int i = 0; i < reads.size(); i++) {
            Read read = reads.get(i);
            Object answer = answers.get(i);
            if (read.nights() == null) {
                SellableSnapshot price = price(read, answer);
                if (price == null) {
                    missingKeys.add(read.key());
                } else {
                    prices.put(read.roomId(), price);
                }
            } else {
                Integer free = lowestFree(read, answer);
                if (free == null) {
                    missingKeys.add(read.key());
                    incomplete.add(read.roomId());
                } else {
                    lowestFree.merge(read.roomId(), free, Math::min);
                }
            }
        }

        for (UUID roomId : roomIds) {
            SellableSnapshot price = prices.get(roomId);
            if (price == null || incomplete.contains(roomId)) {
                offers.put(roomId, RoomOffer.CHECK_AVAILABILITY);
            } else {
                offers.put(roomId, new RoomOffer(price, stay == null ? null : lowestFree.get(roomId)));
            }
        }
        if (!missingKeys.isEmpty()) {
            // A fault, not a normal miss: Booking and payment keeps both keys for every room it sells. Once per page.
            Set<UUID> rooms = offers.entrySet().stream().filter(entry -> !entry.getValue().known())
                .map(Map.Entry::getKey).collect(Collectors.toCollection(LinkedHashSet::new));
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("roomIds", List.copyOf(rooms));
            details.put("missingKeys", List.copyOf(missingKeys));
            attentionLog.raise(AttentionCode.READ_MODEL_KEY_MISSING, details);
        }
        return offers;
    }

    private static List<Read> plan(List<UUID> roomIds, Stay stay) {
        Map<YearMonth, List<LocalDate>> months = new LinkedHashMap<>();
        if (stay != null) {
            stay.nights().forEach(night -> months.computeIfAbsent(YearMonth.from(night), month -> new ArrayList<>()).add(night));
        }
        List<Read> reads = new ArrayList<>();
        for (UUID roomId : roomIds) {
            reads.add(new Read(roomId, ReadModelKeys.price(roomId), null));
            months.forEach((month, nights) -> reads.add(new Read(roomId, ReadModelKeys.availability(roomId, month), nights)));
        }
        return reads;
    }

    private static void send(RedisConnection connection, Read read) {
        byte[] key = bytes(read.key());
        if (read.nights() == null) {
            connection.stringCommands().get(key);
        } else {
            connection.hashCommands().hMGet(key, read.nights().stream().map(ReadModelKeys::night)
                .map(RedisReadModel::bytes).toArray(byte[][]::new));
        }
    }

    private SellableSnapshot price(Read read, Object answer) {
        if (!(answer instanceof String json)) {
            return null;
        }
        try {
            SellableSnapshot price = jsonMapper.readValue(json, SellableSnapshot.class);
            if (price.pricePerNight() == null || price.pricePerNight().currency() == null) {
                log.warn("Read model key {} has no price; showing the room as check availability", read.key());
                return null;
            }
            return price;
        } catch (JacksonException ex) {
            log.warn("Read model key {} is not a price in the v1 format; showing the room as check availability", read.key());
            return null;
        }
    }

    // Null when the month key or any night in it is missing: the stay cannot be judged then
    private static Integer lowestFree(Read read, Object answer) {
        if (!(answer instanceof List<?> values) || values.size() != read.nights().size()) {
            return null;
        }
        int lowest = Integer.MAX_VALUE;
        for (Object value : values) {
            if (value == null) {
                return null;
            }
            try {
                lowest = Math.min(lowest, Math.max(0, Integer.parseInt(value.toString())));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return lowest;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
