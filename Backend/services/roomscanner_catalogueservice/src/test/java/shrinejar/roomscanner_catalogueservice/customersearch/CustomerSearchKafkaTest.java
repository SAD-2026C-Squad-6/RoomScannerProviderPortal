package shrinejar.roomscanner_catalogueservice.customersearch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.shared.event.Topics;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * CP's searches end to end: asked on a real Kafka, matched in a real PostgreSQL, priced from a real Redis that is
 * filled the way Booking and payment does. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext   // closes the application before its containers, or it waits for a Kafka that is gone
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=false",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.listener.auto-startup=true"
})
class CustomerSearchKafkaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration WAIT = Duration.ofSeconds(60);
    private static final String IMAGE_LINK = "https://res.cloudinary.com/test-cloud/image/upload/test-folder/";
    private static final LocalDate CHECK_IN = LocalDate.now().plusDays(30);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    @Autowired
    private JdbcClient db;

    @Autowired
    private StringRedisTemplate redis;

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @BeforeAll
    static void createTopics() throws Exception {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of("pp.requests", "pp.responses", "cp.requests", "cp.responses", Topics.PROFILE_CHANGED,
                Topics.ROOM_SELLABLE, Topics.ROOM_CLOSED, Topics.DEAD_LETTER).stream()
                .map(name -> new NewTopic(name, 1, (short) 1)).toList()).all().get();
        }
    }

    @BeforeEach
    void emptyCatalogue() {
        db.sql("TRUNCATE provider_summary, branch, room_identity, room_listing, room_amenity CASCADE").update();
    }

    // ---------- The catalogue, and Booking and payment's prices ----------

    private UUID provider(String name, String type) {
        UUID providerId = UUID.randomUUID();
        db.sql("""
            INSERT INTO provider_summary (provider_id, company_name, provider_type, logo_url, source_updated_at)
            VALUES (?, ?, ?, 'https://img.example/logo.png', now())
            """).params(providerId, name, type).update();
        return providerId;
    }

    private UUID room(UUID providerId, String status, String type, String... amenities) {
        UUID branchId = UUID.randomUUID();
        UUID roomId = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, 'VN-HCM', 'Riverside', '1 Le Loi')")
            .params(branchId, providerId).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)").params(roomId, branchId, providerId).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, 'River view', ?, 2, ?)")
            .params(roomId, type, status).update();
        for (String amenity : amenities) {
            db.sql("INSERT INTO room_amenity (room_id, amenity_code) VALUES (?, ?)").params(roomId, amenity).update();
        }
        return roomId;
    }

    /** What Booking and payment publishes for a room: its price, and the free rooms for each night from check-in. */
    private UUID onSale(UUID roomId, long price, int... freePerNight) {
        redis.opsForValue().set("price:v1:" + roomId, """
            {"pricePerNight": {"amount": %d, "currency": "USD"}, "baseQuantity": 5, "discount": null, "asOf": "2026-12-24T09:00:00Z"}"""
            .formatted(price));
        for (int night = 0; night < freePerNight.length; night++) {
            LocalDate date = CHECK_IN.plusDays(night);
            redis.opsForHash().put("avail:v1:" + roomId + ":" + YearMonth.from(date), date.toString(), "" + freePerNight[night]);
        }
        return roomId;
    }

    // ---------- CP ----------

    /** Asks as CP does and returns the reply with the same correlationId. */
    private static JsonNode ask(String operation, String fields) throws Exception {
        String correlationId = UUID.randomUUID().toString();
        String request = """
            {"schemaVersion": "1.0", "messageId": "%s", "correlationId": "%s", "operation": "%s", "source": "sea:cp", "target": "sea:pp",
             "sentAt": "2026-12-24T03:00:00Z", "data": {%s}}""".formatted(UUID.randomUUID(), correlationId, operation, fields);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
                 "bootstrap.servers", KAFKA.getBootstrapServers(),
                 "key.serializer", StringSerializer.class.getName(), "value.serializer", StringSerializer.class.getName()));
             KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                 "bootstrap.servers", KAFKA.getBootstrapServers(), "group.id", "cp-" + correlationId, "auto.offset.reset", "earliest",
                 "key.deserializer", StringDeserializer.class.getName(), "value.deserializer", StringDeserializer.class.getName()))) {
            producer.send(new ProducerRecord<>("pp.requests", correlationId, request)).get();
            consumer.subscribe(List.of("pp.responses"));
            Instant end = Instant.now().plus(WAIT);
            while (Instant.now().isBefore(end)) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                    if (correlationId.equals(record.key())) {
                        JsonNode reply = JSON.readTree(record.value());
                        assertThat(reply.get("correlationId").stringValue()).isEqualTo(correlationId);
                        assertThat(reply.get("operation").stringValue()).isEqualTo(operation);
                        return reply;
                    }
                }
            }
        }
        throw new AssertionError("no reply after " + WAIT);
    }

    /** A search in Ho Chi Minh City for three nights, with more fields when given. */
    private static JsonNode search(String moreFields) throws Exception {
        JsonNode reply = ask("catalogue.search", stay() + moreFields);
        assertThat(reply.get("ok").booleanValue()).as(reply.toString()).isTrue();
        return reply.get("data");
    }

    private static String stay() {
        return "\"cityId\": \"VN-HCM\", \"checkIn\": \"%s\", \"checkOut\": \"%s\"".formatted(CHECK_IN, CHECK_IN.plusDays(3));
    }

    private static List<String> names(JsonNode page) {
        return page.get("providers").valueStream().map(provider -> provider.get("name").stringValue()).toList();
    }

    // ---------- K2: catalogue.search ----------

    @Test
    void answersTheWorkedExampleWithPricesAndFreeRooms() throws Exception {
        UUID lotus = provider("Lotus Homestay", "HOMESTAY");
        UUID twin = onSale(room(lotus, "ACTIVE", "SINGLE_TWIN", "FREE_WIFI"), 7000, 3, 1, 2);
        UUID bunk = onSale(room(lotus, "ACTIVE", "BUNK", "FREE_WIFI", "KITCHEN"), 3700, 4, 4, 4);
        onSale(room(provider("Mango Homestay", "HOMESTAY"), "ACTIVE", "DOUBLE", "FREE_WIFI"), 5000, 1, 1, 1);
        onSale(room(provider("Bamboo Homestay", "HOMESTAY"), "ACTIVE", "BUNK", "KITCHEN"), 5000, 1, 1, 1);
        onSale(room(provider("Rex Hotel", "HOTEL"), "ACTIVE", "SINGLE_TWIN", "FREE_WIFI"), 5000, 1, 1, 1);

        JsonNode page = search(", \"keyword\": \"single bed free wifi homestay\"");

        assertThat(names(page)).containsExactly("Lotus Homestay", "Mango Homestay");
        assertThat(page.get("providers").get(0)).isEqualTo(JSON.readTree("""
            {"providerId": "%s", "name": "Lotus Homestay", "type": "HOMESTAY", "logoUrl": "https://img.example/logo.png",
             "roomTypes": ["BUNK", "SINGLE_TWIN"], "amenities": ["FREE_WIFI", "KITCHEN"],
             "lowestPricePerNight": {"amount": 3700, "currency": "USD"}, "highestPricePerNight": {"amount": 7000, "currency": "USD"},
             "quantityAvailable": 5,
             "roomSummaries": [
               {"roomId": "%s", "roomType": "SINGLE_TWIN", "quantityAvailable": 1, "pricePerNight": {"amount": 7000, "currency": "USD"}},
               {"roomId": "%s", "roomType": "BUNK", "quantityAvailable": 4, "pricePerNight": {"amount": 3700, "currency": "USD"}}]}"""
            .formatted(lotus, twin, bunk)));
        assertThat(page.get("hasMore").booleanValue()).isFalse();
        assertThat(page.get("nextCursor").isNull()).isTrue();
    }

    @Test
    void showsOnlyRoomsOnSaleThatAreFreeEveryNight() throws Exception {
        UUID rex = provider("Rex", "HOTEL");
        onSale(room(rex, "DRAFT", "DOUBLE"), 5000, 5, 5, 5);
        onSale(room(rex, "ACTIVE", "DOUBLE"), 5000, 5, 0, 5);          // full on the second night
        onSale(room(UUID.randomUUID(), "ACTIVE", "DOUBLE"), 5000, 5, 5, 5);   // its provider's profile has not arrived
        UUID unknown = room(provider("No price yet", "HOTEL"), "ACTIVE", "DOUBLE");

        JsonNode page = search("");

        assertThat(names(page)).containsExactly("No price yet");
        JsonNode checkAvailability = page.get("providers").get(0);
        assertThat(checkAvailability.get("roomSummaries").get(0).get("roomId").stringValue()).isEqualTo(unknown.toString());
        assertThat(checkAvailability.get("quantityAvailable").isNull()).isTrue();
        assertThat(checkAvailability.get("lowestPricePerNight").isNull()).isTrue();
    }

    @Test
    void cpLoadsTheNextPageWithTheCursorItGot() throws Exception {
        for (String name : List.of("Éclair", "bamboo", "Đà Lạt", "Alpha", "Cúc")) {
            onSale(room(provider(name, "HOTEL"), "ACTIVE", "DOUBLE"), 5000, 1, 1, 1);
        }

        JsonNode first = search(", \"pageSize\": 2");
        JsonNode second = search(", \"pageSize\": 2, \"cursor\": " + first.get("nextCursor"));
        JsonNode third = search(", \"pageSize\": 2, \"cursor\": " + second.get("nextCursor"));

        assertThat(names(first)).containsExactly("Alpha", "bamboo");
        assertThat(names(second)).containsExactly("Cúc", "Đà Lạt");
        assertThat(names(third)).containsExactly("Éclair");
        assertThat(first.get("hasMore").booleanValue()).isTrue();
        assertThat(third.get("hasMore").booleanValue()).isFalse();
    }

    @Test
    void refusesASearchThatBreaksTheRulesAndNamesTheFields() throws Exception {
        JsonNode reply = ask("catalogue.search", "\"cityId\": \"FR-PAR\", \"checkIn\": \"2020-01-01\", \"checkOut\": \"2020-01-02\", \"pageSize\": 500");

        assertThat(reply.get("ok").booleanValue()).isFalse();
        assertThat(reply.get("data").isNull()).isTrue();
        assertThat(reply.get("error").get("code").stringValue()).isEqualTo("INVALID_REQUEST");
        assertThat(reply.get("error").get("details").valueStream().map(detail -> detail.get("field").stringValue()))
            .containsExactly("cityId", "checkIn", "pageSize");
    }

    // ---------- K3: catalogue.provider.get ----------

    private static JsonNode rooms(UUID providerId, String moreFields) throws Exception {
        return ask("catalogue.provider.get", "\"providerId\": \"" + providerId + "\", " + stay() + moreFields);
    }

    private static List<String> roomIds(JsonNode reply) {
        assertThat(reply.get("ok").booleanValue()).as(reply.toString()).isTrue();
        return reply.get("data").get("rooms").valueStream().map(room -> room.get("roomId").stringValue()).toList();
    }

    @Test
    void showsAProvidersFreeRoomsWithEverythingItsPageNeeds() throws Exception {
        UUID rex = provider("Rex", "HOTEL");
        UUID room = onSale(room(rex, "ACTIVE", "DOUBLE", "PETS_ALLOWED", "FREE_WIFI"), 9000, 3, 2, 3);
        redis.opsForValue().set("price:v1:" + room, """
            {"pricePerNight": {"amount": 9000, "currency": "USD"}, "baseQuantity": 5, "asOf": "2026-12-24T09:00:00Z",
             "discount": {"packageId": "4f1d2c3b-0000-4000-8000-000000000010", "name": "Spring Premium 10%", "type": "PERCENT",
                          "value": 10, "currency": null, "effectiveUntil": null}}""");
        for (int position = 2; position >= 1; position--) {
            db.sql("""
                INSERT INTO room_image (image_id, room_id, storage_key, content_type, position)
                VALUES (gen_random_uuid(), ?, ?, 'image/jpeg', ?)
                """).params(room, "photo-" + position, position).update();
        }
        UUID branch = db.sql("SELECT branch_id FROM room_identity WHERE room_id = ?").param(room).query(UUID.class).single();

        JsonNode reply = rooms(rex, "");

        assertThat(roomIds(reply)).containsExactly(room.toString());
        JsonNode shown = reply.get("data").get("rooms").get(0);
        assertThat(shown.get("images").valueStream().map(JsonNode::stringValue))
            .containsExactly(IMAGE_LINK + "photo-1-full.jpg", IMAGE_LINK + "photo-2-full.jpg");
        assertThat(((ObjectNode) shown).without("images")).isEqualTo(JSON.readTree("""
            {"roomId": "%s", "branchId": "%s", "branchName": "Riverside", "branchAddress": "1 Le Loi", "cityId": "VN-HCM",
             "cityName": "Ho Chi Minh City", "name": "River view", "roomType": "DOUBLE", "capacity": 2,
             "amenities": ["FREE_WIFI", "PETS_ALLOWED"], "quantityAvailable": 2, "pricePerNight": {"amount": 9000, "currency": "USD"},
             "premiumDiscount": {"packageId": "4f1d2c3b-0000-4000-8000-000000000010", "name": "Spring Premium 10%%", "type": "PERCENT",
                                 "value": 10, "currency": null, "effectiveUntil": null}}""".formatted(room, branch)));
        assertThat(reply.get("data").get("nextCursor").isNull()).isTrue();
    }

    @Test
    void keepsOnlyThatProvidersFreeRoomsTheCheapestFirst() throws Exception {
        UUID rex = provider("Rex", "HOTEL");
        UUID dear = onSale(room(rex, "ACTIVE", "DOUBLE"), 9000, 1, 1, 1);
        UUID cheap = onSale(room(rex, "ACTIVE", "DOUBLE"), 4000, 1, 1, 1);
        onSale(room(rex, "ACTIVE", "DOUBLE"), 1000, 1, 0, 1);
        onSale(room(rex, "DRAFT", "DOUBLE"), 1000, 1, 1, 1);
        onSale(room(provider("Another", "HOTEL"), "ACTIVE", "DOUBLE"), 1000, 1, 1, 1);

        assertThat(roomIds(rooms(rex, ""))).containsExactly(cheap.toString(), dear.toString());
        assertThat(roomIds(rooms(rex, ", \"roomTypes\": [\"BUNK\"]"))).isEmpty();
    }

    @Test
    void tellsAnUnknownProviderFromOneWithNothingFree() throws Exception {
        UUID full = provider("Full", "HOTEL");
        onSale(room(full, "ACTIVE", "DOUBLE"), 1000, 0, 0, 0);
        UUID nothingOnSale = provider("Not ready", "HOTEL");
        room(nothingOnSale, "DRAFT", "DOUBLE");

        assertThat(roomIds(rooms(full, ""))).isEmpty();
        for (UUID providerId : List.of(nothingOnSale, UUID.randomUUID())) {
            JsonNode reply = rooms(providerId, "");
            assertThat(reply.get("ok").booleanValue()).isFalse();
            assertThat(reply.get("error").get("code").stringValue()).isEqualTo("NOT_FOUND");
        }
    }
}
