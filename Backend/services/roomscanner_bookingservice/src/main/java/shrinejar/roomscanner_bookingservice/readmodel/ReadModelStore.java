package shrinejar.roomscanner_bookingservice.readmodel;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.readmodel.dto.PriceValue;
import shrinejar.roomscanner_bookingservice.readmodel.model.RoomSnapshot;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;
import tools.jackson.databind.json.JsonMapper;

/** Booking's Redis: the prices and free rooms that the Catalogue shows. Only Booking writes them. */
@Repository
class ReadModelStore {

    private static final int MONTHS = 13;   // this month and the next 12
    private static final RedisScript<Long> WRITE_ROOM = RedisScript.of(new ClassPathResource("redis/write_room.lua"), Long.class);

    private final StringRedisTemplate redis;
    private final JsonMapper jsonMapper;

    ReadModelStore(StringRedisTemplate redis, JsonMapper jsonMapper) {
        this.redis = redis;
        this.jsonMapper = jsonMapper;
    }

    /**
     * Writes everything about one room. Does nothing when Redis already has a newer version, which the other copy of
     * Booking can have written in the meantime.
     *
     * @param held how many of the room are held per night; a night that is missing has none
     * @return the newer version that Redis has, or empty when the room was written
     */
    OptionalLong write(RoomSnapshot room, Map<LocalDate, Integer> held, Instant asOf) {
        ZoneId zone = ZoneId.of(room.timeZone());
        YearMonth thisMonth = YearMonth.from(asOf.atZone(zone));
        List<String> keys = new ArrayList<>(List.of("price:v1:" + room.roomId()));
        List<String> values = new ArrayList<>(List.of(
            String.valueOf(room.version()), jsonMapper.writeValueAsString(PriceValue.of(room, asOf))));

        for (int i = 0; i < MONTHS; i++) {
            YearMonth month = thisMonth.plusMonths(i);
            keys.add("avail:v1:" + room.roomId() + ":" + month);
            // Kept for one more day, as it can still be the last day of the month where the guest is
            values.add(String.valueOf(month.plusMonths(1).atDay(2).atStartOfDay(zone).toEpochSecond()));
            values.add(String.valueOf(2 * month.lengthOfMonth()));
            month.atDay(1).datesUntil(month.plusMonths(1).atDay(1)).forEach(night -> {
                values.add(night.toString());
                values.add(String.valueOf(countFree(room, held.getOrDefault(night, 0))));
            });
        }
        long newerVersion = redis.execute(WRITE_ROOM, keys, values.toArray());
        return newerVersion == 0 ? OptionalLong.empty() : OptionalLong.of(newerVersion);
    }

    private static int countFree(RoomSnapshot room, int held) {
        return room.status() == RoomStatus.CLOSED ? 0 : Math.max(0, room.baseQuantity() - held);
    }
}
