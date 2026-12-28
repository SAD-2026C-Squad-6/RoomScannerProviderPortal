package shrinejar.roomscanner_catalogueservice.eventpicks;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

/**
 * A favourited event end to end: CP sends it on a real Kafka, is asked for its ratings, and reads the answer on its
 * own event topic. Prices come from a real Redis. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext   // closes the application before its containers, or it waits for a Kafka that is gone
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=true",
    "app.outbox.relay-delay-ms=200",
    "app.events.check-every-ms=200",
    "app.events.retry-after=2s",                     // 5 minutes in the real service
    "app.partner.reply-waits=1500ms,500ms",          // 18 seconds in the real service
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.listener.auto-startup=true"
})
class EventPicksKafkaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration WAIT = Duration.ofSeconds(60);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    /** What CP has: each provider's Overall rating as JSON. It stays silent about the providers in SILENT. */
    private static final Map<String, String> RATINGS = new ConcurrentHashMap<>();
    private static final Set<String> SILENT = ConcurrentHashMap.newKeySet();
    private static final Queue<ConsumerRecord<String, String>> CP_RECEIVED = new ConcurrentLinkedQueue<>();
    private static Thread cp;
    private static volatile boolean stopped;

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
    static void startCp() throws Exception {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of("pp.requests", "pp.responses", "cp.requests", "cp.responses", "cp.events", Topics.PROFILE_CHANGED,
                Topics.ROOM_SELLABLE, Topics.ROOM_CLOSED, Topics.DEAD_LETTER).stream()
                .map(name -> new NewTopic(name, 1, (short) 1)).toList()).all().get();
        }
        cp = Thread.ofPlatform().daemon().start(EventPicksKafkaTest::playCp);
    }

    @AfterAll
    static void stopCp() throws Exception {
        stopped = true;
        cp.join(5000);
    }

    // ---------- CP ----------

    private static KafkaProducer<String, String> producer() {
        return new KafkaProducer<>(Map.of("bootstrap.servers", KAFKA.getBootstrapServers(),
            "key.serializer", StringSerializer.class.getName(), "value.serializer", StringSerializer.class.getName()));
    }

    private static void playCp() {
        try (KafkaProducer<String, String> producer = producer();
             KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                 "bootstrap.servers", KAFKA.getBootstrapServers(), "group.id", "cp", "auto.offset.reset", "earliest",
                 "key.deserializer", StringDeserializer.class.getName(), "value.deserializer", StringDeserializer.class.getName()))) {
            consumer.subscribe(List.of("cp.requests", "cp.events", "pp.responses"));
            while (!stopped) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(100))) {
                    CP_RECEIVED.add(record);
                    if (record.topic().equals("cp.requests") && !SILENT.contains(record.key())) {
                        JsonNode request = JSON.readTree(record.value());
                        producer.send(new ProducerRecord<>("cp.responses", """
                            {"correlationId": "%s", "operation": "rating.stats.get", "ok": true, "error": null, "data": {"providerId": "%s",
                             "overall": %s, "subcategories": null, "totalReviews": 1, "comments": [], "commentsCursor": null}}"""
                            .formatted(request.get("correlationId").stringValue(), record.key(), RATINGS.get(record.key()))));
                    }
                }
            }
        }
    }

    private static String favourited(String messageId, String eventId, String cityId) {
        return """
            {"schemaVersion": "1.0", "messageId": "%s", "correlationId": "c-%s", "operation": "event.favorited", "source": "sea:cp",
             "target": "sea:pp", "sentAt": "2026-12-24T03:00:00Z",
             "data": {"eventId": "%s", "cityId": "%s", "customerId": "k-1", "event": {"name": "Tet Fair", "location": "Centre",
                      "startsAt": "2027-02-06T01:00:00Z", "endsAt": "2027-02-08T15:00:00Z"}}}""".formatted(messageId, messageId, eventId, cityId);
    }

    private static void send(String message) throws Exception {
        try (KafkaProducer<String, String> producer = producer()) {
            producer.send(new ProducerRecord<>("pp.requests", "k", message)).get();
        }
    }

    /** Waits for this many messages about the event on CP's event topic. */
    private static List<JsonNode> notifications(String eventId, int count) throws InterruptedException {
        Instant end = Instant.now().plus(WAIT);
        List<JsonNode> found = new ArrayList<>();
        while (found.size() < count) {
            assertThat(Instant.now()).as("still waiting after " + WAIT + ", got " + found).isBefore(end);
            Thread.sleep(100);
            found = CP_RECEIVED.stream().filter(record -> record.topic().equals("cp.events") && eventId.equals(record.key()))
                .map(record -> JSON.readTree(record.value())).toList();
        }
        return found;
    }

    // ---------- The catalogue ----------

    private String provider(String name, String cityId, String overall, long price) {
        UUID providerId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        UUID roomId = UUID.randomUUID();
        db.sql("""
            INSERT INTO provider_summary (provider_id, company_name, provider_type, logo_url, source_updated_at)
            VALUES (?, ?, 'HOTEL', 'https://img.example/logo.png', now())
            """).params(providerId, name).update();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, ?, 'B', 'A')")
            .params(branchId, providerId, cityId).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)").params(roomId, branchId, providerId).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, 'Garden twin', 'SINGLE_TWIN', 2, 'ACTIVE')")
            .params(roomId).update();
        redis.opsForValue().set("price:v1:" + roomId, """
            {"pricePerNight": {"amount": %d, "currency": "USD"}, "baseQuantity": 5, "discount": null, "asOf": "2026-12-24T09:00:00Z"}"""
            .formatted(price));
        RATINGS.put(providerId.toString(), overall);
        return providerId.toString();
    }

    @Test
    void cpGetsTheTwoBestRatedProvidersOnItsEventTopic() throws Exception {
        provider("Third", "VN-HCM", "{\"average\": 3.0, \"count\": 50}", 1000);
        String best = provider("Best", "VN-HCM", "{\"average\": 4.8, \"count\": 2}", 9000);
        String unlucky = provider("Second", "VN-HCM", "{\"average\": 4.5, \"count\": 7}", 7000);

        send(favourited("m-1", "e-1", "VN-HCM"));

        JsonNode answer = notifications("e-1", 1).getFirst();
        assertThat(answer.get("operation").stringValue()).isEqualTo("event.notification");
        assertThat(answer.get("correlationId").stringValue()).isEqualTo("c-m-1");
        assertThat(answer.get("ok").booleanValue()).isTrue();
        assertThat(answer.get("error").isNull()).isTrue();
        assertThat(answer.has("eventId")).isFalse();   // the envelope is the contract's, without our outbox's own field
        assertThat(answer.get("data")).isEqualTo(JSON.readTree("""
            {"eventId": "e-1", "cityId": "VN-HCM",
             "event": {"name": "Tet Fair", "location": "Centre", "startsAt": "2027-02-06T01:00:00Z", "endsAt": "2027-02-08T15:00:00Z"},
             "providers": [
               {"providerId": "%s", "name": "Best", "logoUrl": "https://img.example/logo.png", "type": "HOTEL", "overallRating": 4.8,
                "pricePerNight": {"amount": 9000, "currency": "USD"}, "roomName": "Garden twin", "roomType": "SINGLE_TWIN"},
               {"providerId": "%s", "name": "Second", "logoUrl": "https://img.example/logo.png", "type": "HOTEL", "overallRating": 4.5,
                "pricePerNight": {"amount": 7000, "currency": "USD"}, "roomName": "Garden twin", "roomType": "SINGLE_TWIN"}],
             "searchPath": "/search?cityId=VN-HCM"}""".formatted(best, unlucky)));

        send(favourited("m-1", "e-1", "VN-HCM"));
        List<JsonNode> both = notifications("e-1", 2);
        assertThat(both.get(1)).isEqualTo(both.get(0));   // the same messageId too, so CP can drop the copy
        assertThat(CP_RECEIVED).noneMatch(record -> record.topic().equals("pp.responses"));
    }

    @Test
    void aSilentCpGetsTheNotificationLateInsteadOfNever() throws Exception {
        String provider = provider("Quiet", "AU-SYD", "{\"average\": null, \"count\": 0}", 5000);
        SILENT.add(provider);
        send(favourited("m-2", "e-2", "AU-SYD"));
        Instant end = Instant.now().plus(WAIT);
        while (db.sql("SELECT attempts FROM event_inbox WHERE message_id = 'm-2'").query(Integer.class).optional().orElse(0) < 2) {
            assertThat(Instant.now()).as("still waiting for the retry").isBefore(end);
            Thread.sleep(100);
        }
        assertThat(CP_RECEIVED).noneMatch(record -> record.topic().equals("cp.events") && record.key().equals("e-2"));

        SILENT.remove(provider);

        JsonNode pick = notifications("e-2", 1).getFirst().get("data").get("providers").get(0);
        assertThat(pick.get("providerId").stringValue()).isEqualTo(provider);
        assertThat(pick.get("overallRating").isNull()).isTrue();
    }

    @Test
    void failuresAndEmptyCitiesAreAnsweredOnTheEventTopicToo() throws Exception {
        send(favourited("m-3", "e-3", "FR-PAR"));
        send(favourited("m-4", "e-4", "VN-HAN"));

        JsonNode refusal = notifications("e-3", 1).getFirst();
        assertThat(refusal.get("ok").booleanValue()).isFalse();
        assertThat(refusal.get("data").isNull()).isTrue();
        assertThat(refusal.get("error").get("code").stringValue()).isEqualTo("INVALID_REQUEST");
        JsonNode empty = notifications("e-4", 1).getFirst();
        assertThat(empty.get("ok").booleanValue()).isTrue();
        assertThat(empty.get("data").get("providers")).isEmpty();
    }
}
