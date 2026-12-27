package shrinejar.roomscanner_catalogueservice.readmodel;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.SellableSnapshot;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiError;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import tools.jackson.databind.json.JsonMapper;

/**
 * DEVELOPMENT ONLY (active with the "dev" Spring profile): writes a room's read-model keys the way Booking and
 * payment would, so prices and free rooms show while Booking and payment does not publish them yet. Needs a Redis
 * user that may write, i.e. a local Redis, never the team's read-only one. Never enable "dev" in a deployment.
 */
@Profile("dev")
@RestController
@RequestMapping("/dev/read-model")
class DevReadModelController {

    record SeedBody(Money pricePerNight, Integer freeRooms, Integer days) {}

    private final StringRedisTemplate redis;
    private final JsonMapper jsonMapper;

    DevReadModelController(StringRedisTemplate redis, JsonMapper jsonMapper) {
        this.redis = redis;
        this.jsonMapper = jsonMapper;
    }

    // Body, all optional: {"pricePerNight": {"amount": 5000, "currency": "USD"}, "freeRooms": 3, "days": 90}
    @PostMapping("/rooms/{roomId}")
    ResponseEntity<?> seed(@PathVariable UUID roomId, @RequestBody(required = false) SeedBody body) {
        Money price = body != null && body.pricePerNight() != null ? body.pricePerNight() : new Money(5000, "USD");
        int freeRooms = body != null && body.freeRooms() != null ? body.freeRooms() : 3;
        int days = body != null && body.days() != null ? body.days() : 90;
        if (price.amount() < 0 || price.currency() == null || freeRooms < 0 || days < 1 || days > 400) {
            return ApiError.response(ErrorCode.INVALID_VALUE, "Use a price of at least 0, freeRooms of at least 0 and 1 to 400 days.");
        }

        Map<String, Object> stored = new LinkedHashMap<>(jsonMapper.convertValue(
            new SellableSnapshot(price, freeRooms, null, OffsetDateTime.now(ZoneOffset.UTC)), Map.class));
        stored.put("version", 1);
        redis.opsForValue().set(ReadModelKeys.price(roomId), jsonMapper.writeValueAsString(stored));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Map<YearMonth, Map<String, String>> months = new LinkedHashMap<>();
        today.datesUntil(today.plusDays(days)).forEach(night -> months
            .computeIfAbsent(YearMonth.from(night), month -> new LinkedHashMap<>())
            .put(ReadModelKeys.night(night), String.valueOf(freeRooms)));
        months.forEach((month, nights) -> redis.opsForHash().putAll(ReadModelKeys.availability(roomId, month), nights));
        return ResponseEntity.ok(Map.of("priceKey", ReadModelKeys.price(roomId), "nights", days));
    }
}
