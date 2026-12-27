package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

/**
 * B2 end to end: Booking and payment's room.sellable on a real Kafka, the room on a real PostgreSQL, and search
 * seeing only rooms Booking accepted. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=false",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.listener.auto-startup=true",
    "app.kafka.retry.interval-ms=100"
})
class RoomActivationKafkaTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    @Autowired
    private SearchExternalApi searchExternalApi;

    @Autowired
    private JdbcClient db;

    private final UUID providerId = UUID.randomUUID();
    private final Logger attentionLogger = (Logger) LoggerFactory.getLogger("ATTENTION");
    private final ListAppender<ILoggingEvent> attention = new ListAppender<>();

    record Listing(String status, String draftReason, int version) {}

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @BeforeAll
    static void createTopics() throws Exception {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(Topics.ROOM_SELLABLE, 3, (short) 1),
                new NewTopic(Topics.DEAD_LETTER, 3, (short) 1))).all().get();
        }
    }

    @BeforeEach
    void setUp() {
        attention.start();
        attentionLogger.addAppender(attention);
        db.sql("INSERT INTO provider_summary (provider_id, company_name, provider_type, source_updated_at) VALUES (?, 'Lotus Homestay', 'HOMESTAY', now())")
            .param(providerId).update();
    }

    @AfterEach
    void stopListening() {
        attentionLogger.detachAppender(attention);
    }

    private UUID draftRoom() {
        UUID branchId = UUID.randomUUID();
        UUID roomId = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, 'VN-HCM', 'B', 'A')")
            .params(branchId, providerId).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)").params(roomId, branchId, providerId).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, 'Twin', 'SINGLE_TWIN', 2, 'DRAFT')")
            .param(roomId).update();
        return roomId;
    }

    private Listing listing(UUID roomId) {
        return db.sql("SELECT status, draft_reason, version FROM room_listing WHERE room_id = ?").param(roomId)
            .query(Listing.class).single();
    }

    private List<UUID> searchable() {
        return searchExternalApi.search(new SearchQuery("VN-HCM", providerId, null, Set.of(), Set.of(), Set.of()))
            .stream().map(RoomMatch::roomId).toList();
    }

    private static void send(UUID roomId, String json) throws Exception {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
            "bootstrap.servers", KAFKA.getBootstrapServers(),
            "key.serializer", StringSerializer.class.getName(),
            "value.serializer", StringSerializer.class.getName()))) {
            producer.send(new ProducerRecord<>(Topics.ROOM_SELLABLE, roomId.toString(), json)).get();
        }
    }

    private static String sellable(UUID roomId, boolean accepted, String reason) {
        return "{\"eventId\": \"%s\", \"roomId\": \"%s\", \"accepted\": %s, \"reason\": %s}"
            .formatted(UUID.randomUUID(), roomId, accepted, reason == null ? "null" : "\"" + reason + "\"");
    }

    private static <T> T eventually(Supplier<Optional<T>> check) throws InterruptedException {
        Instant end = Instant.now().plus(WAIT);
        while (Instant.now().isBefore(end)) {
            Optional<T> value = check.get();
            if (value.isPresent()) {
                return value.get();
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Nothing arrived within " + WAIT);
    }

    @Test
    void anAcceptedDraftGoesLiveAndALateReplyChangesNothing() throws Exception {
        UUID roomId = draftRoom();
        assertThat(searchable()).doesNotContain(roomId);   // a draft is never found

        send(roomId, sellable(roomId, true, null));
        eventually(() -> Optional.of(listing(roomId)).filter(room -> room.status().equals("ACTIVE")));
        assertThat(searchable()).contains(roomId);

        // A repeat, and a refusal that comes too late, both leave the live room alone
        send(roomId, sellable(roomId, true, null));
        send(roomId, sellable(roomId, false, "Too late"));
        // One room's replies are handled in order, so once this last one is set aside the two above are done
        String marker = "{\"roomId\": \"" + roomId + "\", \"marker\": true}";
        send(roomId, marker);
        eventually(() -> deadLetters().stream().filter(record -> record.value().equals(marker)).findFirst());
        assertThat(listing(roomId)).isEqualTo(new Listing("ACTIVE", null, 2));
    }

    @Test
    void aRefusedDraftStaysDraftWithBookingsReasonAndOutOfSearch() throws Exception {
        UUID roomId = draftRoom();

        send(roomId, sellable(roomId, false, "Price below the minimum for Ho Chi Minh City"));

        Listing refused = eventually(() -> Optional.of(listing(roomId)).filter(room -> room.draftReason() != null));
        assertThat(refused).isEqualTo(new Listing("DRAFT", "Price below the minimum for Ho Chi Minh City", 2));
        assertThat(searchable()).doesNotContain(roomId);
    }

    @Test
    void setsAsideAReplyWithoutAnAnswerAndRaisesDlqMessage() throws Exception {
        UUID roomId = draftRoom();

        send(roomId, "{\"roomId\": \"" + roomId + "\"}");

        ConsumerRecord<String, String> setAside = eventually(() -> deadLetters().stream()
            .filter(record -> roomId.toString().equals(record.key())).findFirst());
        assertThat(new String(setAside.headers().lastHeader("kafka_dlt-original-topic").value())).isEqualTo(Topics.ROOM_SELLABLE);
        assertThat(attention.list).anySatisfy(line -> assertThat(line.getFormattedMessage())
            .startsWith("DLQ_MESSAGE").contains(roomId.toString(), "accepted"));
        assertThat(listing(roomId).status()).isEqualTo("DRAFT");
    }

    private static List<ConsumerRecord<String, String>> deadLetters() {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
            "bootstrap.servers", KAFKA.getBootstrapServers(),
            "group.id", "test-" + UUID.randomUUID(),
            "auto.offset.reset", "earliest",
            "key.deserializer", StringDeserializer.class.getName(),
            "value.deserializer", StringDeserializer.class.getName()))) {
            consumer.subscribe(List.of(Topics.DEAD_LETTER));
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            Instant end = Instant.now().plusSeconds(5);
            while (Instant.now().isBefore(end)) {
                int before = found.size();
                consumer.poll(Duration.ofMillis(500)).forEach(found::add);
                if (!found.isEmpty() && found.size() == before) {
                    break;   // read everything there is
                }
            }
            return found;
        }
    }
}
