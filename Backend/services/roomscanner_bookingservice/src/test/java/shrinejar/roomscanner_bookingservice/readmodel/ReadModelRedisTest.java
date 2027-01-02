package shrinejar.roomscanner_bookingservice.readmodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;

import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.readmodel.model.RoomSnapshot;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Every change of a room's price or free rooms reaches a real Redis, in the form the Catalogue reads. */
@TestPropertySource(properties = {
    "app.read-model.writer-enabled=true",
    "app.read-model.write-delay-ms=100"
})
class ReadModelRedisTest extends DatabaseTest {

    private static final int SHARD = 1;
    private static final UUID PROVIDER = PROVIDER_ON_SHARD_1;
    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");   // where saveRoom puts its rooms

    // The password is the one DatabaseTest sets
    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
        .withCommand("redis-server", "--requirepass", "not-used").withExposedPorts(6379);

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private ReadModelWriter readModelWriter;

    @Autowired
    private ReadModelStore readModelStore;

    @Autowired
    private ReadModelRepository readModelRepository;

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    @Autowired
    private RoomExternalApi roomExternalApi;

    @Autowired
    private JsonMapper jsonMapper;

    private final LocalDate nextMonth = LocalDate.now(SYDNEY).plusMonths(1).withDayOfMonth(1);

    @DynamicPropertySource
    static void redis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    // Until Redis has the room as it is in the database now
    private void waitUntilWritten(int shard, UUID roomId) throws InterruptedException {
        Instant end = Instant.now().plus(Duration.ofSeconds(20));
        while (!db(shard).sql("SELECT published_version = read_model_version FROM room WHERE room_id = :roomId")
            .param("roomId", roomId).query(Boolean.class).single()) {
            assertThat(Instant.now()).as("written in time").isBefore(end);
            Thread.sleep(50);
        }
    }

    private JsonNode price(UUID roomId) throws InterruptedException {
        waitUntilWritten(SHARD, roomId);
        return jsonMapper.readTree(redis.opsForValue().get("price:v1:" + roomId));
    }

    private Integer free(UUID roomId, LocalDate night) throws InterruptedException {
        waitUntilWritten(SHARD, roomId);
        Object free = redis.opsForHash().get("avail:v1:" + roomId + ":" + YearMonth.from(night), night.toString());
        return free == null ? null : Integer.valueOf(free.toString());
    }

    private String send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("X-Provider-Id", PROVIDER).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    }

    private void hold(UUID roomId, LocalDate checkIn, LocalDate checkOut, int quantity) {
        assertThat(transaction(SHARD).<Boolean>execute(status -> inventoryExternalApi.hold((short) SHARD,
            roomExternalApi.lock((short) SHARD, PROVIDER, roomId).orElseThrow(), checkIn, checkOut, quantity))).isTrue();
    }

    @Test
    void aNewRoomGetsItsPriceAndThirteenMonthsOfNights() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER, 3, null);

        JsonNode price = price(roomId);
        assertThat(price.get("pricePerNight").toString()).isEqualTo("{\"amount\":10005,\"currency\":\"USD\"}");
        assertThat(price.get("baseQuantity").intValue()).isEqualTo(3);
        assertThat(price.get("closed").booleanValue()).isFalse();
        assertThat(price.get("version").longValue()).isEqualTo(1);
        assertThat(price.get("discount").isNull()).isTrue();
        assertThat(Instant.parse(price.get("asOf").stringValue())).isBetween(Instant.now().minusSeconds(30), Instant.now().plusSeconds(1));

        assertThat(redis.keys("avail:v1:" + roomId + ":*")).hasSize(13);
        YearMonth last = YearMonth.from(nextMonth).plusMonths(11);
        assertThat(free(roomId, last.atEndOfMonth())).isEqualTo(3);
        Map<Object, Object> month = redis.opsForHash().entries("avail:v1:" + roomId + ":" + last);
        assertThat(month).hasSize(last.lengthOfMonth() + 1).containsEntry("version", "1");
        // To the end of the day after the month
        long expiresAt = last.plusMonths(1).atDay(2).atStartOfDay(SYDNEY).toEpochSecond();
        assertThat(Instant.now().getEpochSecond() + redis.getExpire("avail:v1:" + roomId + ":" + last)).isBetween(expiresAt - 5, expiresAt + 5);
    }

    @Test
    void aStayTakesItsNightsAndGivesThemBack() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER, 3, null);
        LocalDate checkIn = nextMonth.minusDays(1);   // the nights are in two months
        waitUntilWritten(SHARD, roomId);

        hold(roomId, checkIn, checkIn.plusDays(3), 2);
        assertThat(free(roomId, checkIn)).isEqualTo(1);
        assertThat(free(roomId, checkIn.plusDays(2))).isEqualTo(1);
        assertThat(free(roomId, checkIn.plusDays(3))).as("the morning of check-out").isEqualTo(3);
        assertThat(price(roomId).get("version").longValue()).as("raised once for the whole stay").isEqualTo(2);

        hold(roomId, checkIn, checkIn.plusDays(1), 1);
        assertThat(free(roomId, checkIn)).isZero();

        transaction(SHARD).executeWithoutResult(status ->
            inventoryExternalApi.release((short) SHARD, roomId, checkIn, checkIn.plusDays(3), 2));
        assertThat(free(roomId, checkIn)).isEqualTo(2);
        assertThat(free(roomId, checkIn.plusDays(2))).isEqualTo(3);
    }

    @Test
    void aStayThatIsNotSavedChangesNothing() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER, 3, null);
        waitUntilWritten(SHARD, roomId);

        transaction(SHARD).executeWithoutResult(status -> {
            inventoryExternalApi.hold((short) SHARD, roomExternalApi.lock((short) SHARD, PROVIDER, roomId).orElseThrow(),
                nextMonth, nextMonth.plusDays(1), 3);
            status.setRollbackOnly();
        });

        assertThat(price(roomId).get("version").longValue()).isEqualTo(1);
        assertThat(free(roomId, nextMonth)).isEqualTo(3);
    }

    @Test
    void theQuantityAndEveryChangeOfThePackageAreShown() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER, 3, null);
        send(patch("/api/v1/rooms/{roomId}/sellable", roomId), "{\"baseQuantity\": 5}");
        assertThat(price(roomId).get("baseQuantity").intValue()).isEqualTo(5);
        assertThat(free(roomId, nextMonth)).isEqualTo(5);

        String name = "Read model " + roomId.toString().substring(0, 8);
        String packageId = jsonMapper.readTree(send(post("/api/v1/discounts"),
            "{\"name\": \"" + name + "\", \"type\": \"PERCENT\", \"value\": 10}")).get("packageId").stringValue();
        send(put("/api/v1/rooms/{roomId}/discount", roomId), "{\"packageId\": \"" + packageId + "\"}");
        assertThat(price(roomId).get("discount").toString()).isEqualTo(
            "{\"packageId\":\"" + packageId + "\",\"name\":\"" + name + "\",\"type\":\"PERCENT\",\"value\":10,\"currency\":null,\"effectiveUntil\":null}");

        send(patch("/api/v1/discounts/{packageId}", packageId), "{\"version\": 1, \"value\": 20}");
        assertThat(price(roomId).get("discount").get("value").intValue()).isEqualTo(20);

        send(post("/api/v1/discounts/{packageId}/cancel", packageId), "{}");
        assertThat(price(roomId).get("discount").isNull()).isTrue();
    }

    @Test
    void anotherProvidersPackageIsNoDiscount() throws Exception {
        UUID packageId = UUID.randomUUID();
        db(SHARD).sql("INSERT INTO discount_package (package_id, provider_id, name, percent_off) VALUES (:id, gen_random_uuid(), 'Not yours', 10)")
            .param("id", packageId).update();

        assertThat(price(saveRoom(SHARD, PROVIDER, 1, packageId)).get("discount").isNull()).isTrue();
    }

    @Test
    void aClosedRoomHasNothingFree() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER, 3, null);
        waitUntilWritten(SHARD, roomId);

        db(SHARD).sql("UPDATE room SET status = 'CLOSED' WHERE room_id = :roomId").param("roomId", roomId).update();

        assertThat(price(roomId).get("closed").booleanValue()).isTrue();
        assertThat(free(roomId, nextMonth)).isZero();
    }

    @Test
    void bothShardsAreWrittenAndLostKeysComeBack() throws Exception {
        UUID roomOnShard0 = saveRoom(0, PROVIDER_ON_SHARD_0, 1, null);
        UUID roomOnShard1 = saveRoom(1, PROVIDER_ON_SHARD_1, 1, null);
        waitUntilWritten(0, roomOnShard0);
        waitUntilWritten(1, roomOnShard1);
        Set<String> keys = redis.keys("*:v1:" + roomOnShard0 + "*");
        keys.addAll(redis.keys("*:v1:" + roomOnShard1 + "*"));
        assertThat(keys).hasSize(28);
        redis.delete(keys);

        readModelWriter.rewriteAll();

        Instant end = Instant.now().plus(Duration.ofSeconds(20));
        while (redis.countExistingKeys(keys) < 28) {
            assertThat(Instant.now()).as("written again in time").isBefore(end);
            Thread.sleep(50);
        }
    }

    @Test
    void aChangeMadeWhileRedisIsDownIsWrittenOnceItIsBack() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER, 3, null);
        waitUntilWritten(SHARD, roomId);

        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            send(patch("/api/v1/rooms/{roomId}/sellable", roomId), "{\"baseQuantity\": 7}");
            Thread.sleep(2500);   // longer than one try waits for Redis
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }

        assertThat(price(roomId).get("baseQuantity").intValue()).isEqualTo(7);
    }

    @Test
    void anOlderVersionNeverReplacesANewerOne() {
        UUID roomId = UUID.randomUUID();
        assertThat(readModelStore.write(snapshot(roomId, 10, 4), Map.of(), Instant.now())).isEmpty();
        assertThat(readModelStore.write(snapshot(roomId, 9, 1), Map.of(), Instant.now())).hasValue(10);

        String month = "avail:v1:" + roomId + ":" + YearMonth.from(nextMonth);
        assertThat(jsonMapper.readTree(redis.opsForValue().get("price:v1:" + roomId)).get("baseQuantity").intValue()).isEqualTo(4);
        assertThat(redis.opsForHash().get(month, nextMonth.toString())).isEqualTo("4");

        // The same version again is written, which moves the months forward and brings back what was lost
        redis.delete(month);
        readModelStore.write(snapshot(roomId, 10, 4), Map.of(), Instant.now());
        assertThat(redis.opsForHash().get(month, nextMonth.toString())).isEqualTo("4");
    }

    // As after a backup of the database was restored
    @Test
    void aDatabaseThatIsBehindRedisCatchesUp() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER, 3, null);
        waitUntilWritten(SHARD, roomId);
        readModelStore.write(snapshot(roomId, 40, 9), Map.of(), Instant.now());

        send(patch("/api/v1/rooms/{roomId}/sellable", roomId), "{\"baseQuantity\": 5}");

        JsonNode price = price(roomId);
        assertThat(price.get("baseQuantity").intValue()).isEqualTo(5);
        assertThat(price.get("version").longValue()).isEqualTo(41);
        assertThat(free(roomId, nextMonth)).isEqualTo(5);
    }

    @Test
    void whenTheOtherCopyWasFasterTheVersionStaysAsItIs() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER, 3, null);
        waitUntilWritten(SHARD, roomId);

        assertThat(readModelRepository.raiseVersionAbove((short) SHARD, roomId, 1)).isFalse();
        assertThat(price(roomId).get("version").longValue()).isEqualTo(1);
    }

    @Test
    void theMonthsAreThoseOfTheRoomsOwnCity() {
        UUID roomId = UUID.randomUUID();
        // Still 31 January in UTC, already 1 February in Sydney
        readModelStore.write(snapshot(roomId, 1, 2), Map.of(LocalDate.of(2099, 2, 14), 5), Instant.parse("2099-01-31T14:00:00Z"));

        assertThat(redis.keys("avail:v1:" + roomId + ":*")).hasSize(13)
            .contains("avail:v1:" + roomId + ":2099-02", "avail:v1:" + roomId + ":2100-02");
        assertThat(redis.opsForHash().entries("avail:v1:" + roomId + ":2099-02"))
            .containsEntry("2099-02-13", "2").containsEntry("2099-02-14", "0").doesNotContainKey("2099-03-01");
    }

    private static RoomSnapshot snapshot(UUID roomId, long version, int quantity) {
        return new RoomSnapshot(roomId, "Australia/Sydney", 10005, "USD", quantity, RoomStatus.ON_SALE, version, null, null, null);
    }
}
