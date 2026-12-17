package shrinejar.roomscanner_catalogueservice.readmodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * C8 over HTTP with a real PostgreSQL and Redis: a room's details show what it sells for, read from the read model
 * on every call and never stored here. The dev profile's seed plays Booking and payment's writes. Skipped when
 * Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = { "app.outbox.relay-enabled=false", "spring.kafka.listener.auto-startup=false",
    "app.archive.resend-enabled=false", "spring.profiles.active=dev" })
@AutoConfigureMockMvc
class RoomDetailReadModelTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private JsonMapper jsonMapper;

    private final UUID providerId = UUID.randomUUID();
    private final Logger attentionLogger = (Logger) LoggerFactory.getLogger("ATTENTION");
    private final ListAppender<ILoggingEvent> attention = new ListAppender<>();

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @BeforeEach
    void listen() {
        attention.start();
        attentionLogger.addAppender(attention);
    }

    @AfterEach
    void stopListening() {
        attentionLogger.detachAppender(attention);
    }

    private UUID room(String status) {
        UUID branchId = UUID.randomUUID();
        UUID roomId = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, 'VN-HCM', 'B', 'A')")
            .params(branchId, providerId).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)").params(roomId, branchId, providerId).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, 'Deluxe', 'DOUBLE', 2, ?)")
            .params(roomId, status).update();
        return roomId;
    }

    private JsonNode details(UUID roomId) throws Exception {
        MockHttpServletResponse response = mockMvc.perform(get(ApiPaths.CATALOGUE + "/rooms/" + roomId)
            .header(ProviderIdHeader.NAME, providerId)).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        return jsonMapper.readTree(response.getContentAsString());
    }

    @Test
    void anActiveRoomShowsThePriceBookingPublished() throws Exception {
        UUID roomId = room("ACTIVE");
        redis.opsForValue().set("price:v1:" + roomId, """
            {"pricePerNight": {"amount": 12000, "currency": "USD"}, "baseQuantity": 3,
             "discount": {"packageId": "4f1d2c3b-0000-4000-8000-000000000010", "name": "Spring Premium 10%",
                          "type": "PERCENT", "value": 10, "currency": null, "effectiveUntil": null},
             "asOf": "2026-12-17T09:00:00Z", "version": 4}""");

        JsonNode room = details(roomId);

        assertThat(room.get("sellable").get("pricePerNight").get("amount").asLong()).isEqualTo(12000);
        assertThat(room.get("sellable").get("baseQuantity").asInt()).isEqualTo(3);
        assertThat(room.get("sellable").get("discount").get("type").asString()).isEqualTo("PERCENT");
        assertThat(room.get("sellable").get("asOf").asString()).isEqualTo("2026-12-17T09:00:00Z");
        assertThat(room.has("sellableStatus")).isFalse();   // only sent when there is no sellable
        assertThat(room.get("sellable").has("version")).isFalse();
    }

    @Test
    void anActiveRoomWithoutAPriceIsUnavailableAndAPersonIsTold() throws Exception {
        UUID roomId = room("ACTIVE");

        JsonNode room = details(roomId);

        assertThat(room.get("sellable").isNull()).isTrue();
        assertThat(room.get("sellableStatus").asString()).isEqualTo("UNAVAILABLE");
        assertThat(attention.list).singleElement().satisfies(line -> assertThat(line.getFormattedMessage())
            .startsWith("READ_MODEL_KEY_MISSING").contains("price:v1:" + roomId));
    }

    @Test
    void aDraftIsUnavailableWithoutAskingTheReadModel() throws Exception {
        UUID roomId = room("DRAFT");

        JsonNode room = details(roomId);

        assertThat(room.get("sellableStatus").asString()).isEqualTo("UNAVAILABLE");
        assertThat(attention.list).isEmpty();
    }

    @Test
    void theDevSeedPlaysBookingSoPricesShowLocally() throws Exception {
        UUID roomId = room("ACTIVE");

        MockHttpServletResponse seeded = mockMvc.perform(post("/dev/read-model/rooms/" + roomId)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"pricePerNight\": {\"amount\": 9900, \"currency\": \"USD\"}, \"freeRooms\": 2, \"days\": 40}"))
            .andReturn().getResponse();

        assertThat(seeded.getStatus()).isEqualTo(200);
        assertThat(details(roomId).get("sellable").get("pricePerNight").get("amount").asLong()).isEqualTo(9900);
        assertThat(redis.keys("avail:v1:" + roomId + ":*")).hasSizeBetween(2, 3);   // 40 nights span 2 or 3 months
    }

    @Test
    void neverStoresPricesOrAvailabilityInTheCatalogue() {
        List<String> columns = db.sql("""
            SELECT table_name || '.' || column_name FROM information_schema.columns
            WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
            """).query(String.class).list();

        assertThat(columns).isNotEmpty().noneMatch(column -> column.contains("price") || column.contains("rate")
            || column.contains("quantity") || column.contains("avail") || column.contains("discount"));
    }
}
