package shrinejar.roomscanner_bookingservice.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Rooms go on sale and off again, end to end: the Catalogue's events on a real Kafka, the room on its provider's shard
 * in a real PostgreSQL, and the answers back on Kafka. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "eureka.client.enabled=false",
    "spring.data.redis.password=not-used",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "app.db.pool.connection-timeout-ms=1000",
    "app.kafka.retry.interval-ms=100",
    "app.outbox.relay-delay-ms=200",
    "app.read-model.writer-enabled=false"
})
class RoomSaleKafkaTest {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final UUID PROVIDER_ON_SHARD_0 = UUID.fromString("9daf4ec4-f022-5c60-857c-7075316d9512");
    private static final UUID PROVIDER_ON_SHARD_1 = UUID.fromString("7e9b81f4-2b89-4888-acc1-923a5d5261b2");

    // Both shards are databases in one PostgreSQL, which saves memory
    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    // Like the team's Kafka, it does not create topics by itself
    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    @Autowired
    @Qualifier("bookingDBClients")
    private Map<Short, JdbcClient> shardClients;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    private final UUID roomId = UUID.randomUUID();
    private final Logger attentionLogger = (Logger) LoggerFactory.getLogger("ATTENTION");
    private final ListAppender<ILoggingEvent> attention = new ListAppender<>();

    record SavedRoom(UUID providerId, String timeZone, long nightlyRate, String currency, int baseQuantity, UUID packageId, String status) {}

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("app.db.shard-urls[0]", () -> shardUrl(0));
        registry.add("app.db.shard-urls[1]", () -> shardUrl(1));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @BeforeAll
    static void createShardsAndTopics() throws Exception {
        asAdmin("CREATE DATABASE shard_0");
        asAdmin("CREATE DATABASE shard_1");
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(Topics.ROOM_EVENTS, Topics.ROOM_SELLABLE, Topics.ROOM_CLOSED, Topics.PARTNER_ANSWERS, Topics.SHARD_0, Topics.SHARD_1,
                Topics.DEAD_LETTER)
                .stream().map(name -> new NewTopic(name, 3, (short) 1)).toList()).all().get();
        }
    }

    @BeforeEach
    void listenForAttention() {
        attention.start();
        attentionLogger.addAppender(attention);
    }

    @AfterEach
    void stopListening() {
        attentionLogger.detachAppender(attention);
    }

    @Test
    void aNewRoomIsSavedOnItsProvidersShardAndAnswered() {
        UUID packageId = UUID.randomUUID();
        send(roomCreated(PROVIDER_ON_SHARD_1, "Australia/Sydney", 12000, "USD", 3, packageId));

        JsonNode answer = waitForAnswers(1).getFirst();

        assertThat(answer.get("accepted").booleanValue()).isTrue();
        assertThat(answer.get("reason").isNull()).isTrue();
        assertThat(UUID.fromString(answer.get("eventId").asString())).isNotNull();
        assertThat(savedRooms(1)).containsExactly(
            new SavedRoom(PROVIDER_ON_SHARD_1, "Australia/Sydney", 12000, "USD", 3, packageId, "ON_SALE"));
        assertThat(savedRooms(0)).isEmpty();
    }

    @Test
    void aRepeatedMessageKeepsTheSavedRoomAndIsAnsweredAgain() {
        send(roomCreated(PROVIDER_ON_SHARD_0, "Asia/Ho_Chi_Minh", 5000, "USD", 2, null));
        waitForAnswers(1);

        send(roomCreated(PROVIDER_ON_SHARD_0, "Asia/Ho_Chi_Minh", 9999, "USD", 7, null));

        assertThat(waitForAnswers(2)).allSatisfy(answer -> assertThat(answer.get("accepted").booleanValue()).isTrue());
        assertThat(savedRooms(0)).containsExactly(
            new SavedRoom(PROVIDER_ON_SHARD_0, "Asia/Ho_Chi_Minh", 5000, "USD", 2, null, "ON_SALE"));
    }

    @Test
    void aRoomBookingCannotSellIsRefusedWithAReasonAndNotSaved() {
        send(roomCreated(PROVIDER_ON_SHARD_0, "Asia/Ho_Chi_Minh", 5000, "VND", 2, null));

        JsonNode answer = waitForAnswers(1).getFirst();

        assertThat(answer.get("accepted").booleanValue()).isFalse();
        assertThat(answer.get("reason").asString()).isEqualTo("The price must be in USD.");
        assertThat(savedRooms(0)).isEmpty();
    }

    @Test
    void anArchivedRoomIsClosedOnceAndEveryRequestIsAnswered() {
        UUID requestId = UUID.randomUUID();
        String archiveRequested = """
            {"type": "room.archive-requested", "eventId": "%s", "roomId": "%s", "providerId": "%s", "requestId": "%s", "occurredAt": "%s"}
            """.formatted(UUID.randomUUID(), roomId, PROVIDER_ON_SHARD_1, requestId, OffsetDateTime.now());

        send(roomCreated(PROVIDER_ON_SHARD_1, "Australia/Sydney", 12000, "USD", 3, null));
        send(archiveRequested);
        waitUntil(() -> messages(Topics.ROOM_CLOSED).size() == 1);
        send(archiveRequested);
        waitUntil(() -> messages(Topics.ROOM_CLOSED).size() == 2);

        assertThat(savedRooms(1)).extracting(SavedRoom::status).containsExactly("CLOSED");
        List<JsonNode> closed = messages(Topics.ROOM_CLOSED).stream().map(message -> jsonMapper.readTree(message.value())).toList();
        assertThat(closed).allSatisfy(answer -> {
            assertThat(answer.get("roomId").asString()).isEqualTo(roomId.toString());
            assertThat(answer.get("requestId").asString()).isEqualTo(requestId.toString());
            assertThat(answer.get("closedAt")).isEqualTo(closed.getFirst().get("closedAt"));
        });
        // The Catalogue reads it like this
        assertThat(OffsetDateTime.parse(closed.getFirst().get("closedAt").asString()).toInstant())
            .isBetween(Instant.now().minusSeconds(60), Instant.now());
    }

    @Test
    void aBrokenMessageIsSetAsideAtOnceAndTheNextOneIsStillHandled() {
        String broken = roomCreated(PROVIDER_ON_SHARD_0, "Mars/Olympus", 5000, "USD", 2, null);
        send(broken);
        send("{\"type\": \"room.painted\", \"roomId\": \"" + roomId + "\"}");   // not for us: skipped
        send(roomCreated(PROVIDER_ON_SHARD_0, "Asia/Ho_Chi_Minh", 5000, "USD", 2, null));

        waitForAnswers(1);

        List<ConsumerRecord<String, String>> setAside = messages(Topics.DEAD_LETTER);
        assertThat(setAside).singleElement().satisfies(message -> {
            assertThat(message.value()).isEqualTo(broken);
            assertThat(new String(message.headers().lastHeader("kafka_dlt-original-topic").value())).isEqualTo(Topics.ROOM_EVENTS);
        });
        assertThat(attention.list).singleElement().satisfies(line ->
            assertThat(line.getFormattedMessage()).startsWith("DLQ_MESSAGE").contains(roomId.toString(), "Mars/Olympus"));
    }

    @Test
    void aFailureThatStaysIsSetAsideAfterItsTries() {
        shardClients.get((short) 0).sql("ALTER TABLE room RENAME TO room_hidden").update();
        try {
            send(roomCreated(PROVIDER_ON_SHARD_0, "Asia/Ho_Chi_Minh", 5000, "USD", 2, null));

            waitUntil(() -> messages(Topics.DEAD_LETTER).size() == 1);
        } finally {
            shardClients.get((short) 0).sql("ALTER TABLE room_hidden RENAME TO room").update();
        }
        assertThat(attention.list).hasSize(1);
        assertThat(messages(Topics.ROOM_SELLABLE)).isEmpty();   // no answer without a saved room
    }

    @Test
    void whileOneShardIsDownTheOtherGoesOnAndNothingIsLost() throws Exception {
        UUID waitingRoom = UUID.randomUUID();
        asAdmin("ALTER DATABASE shard_1 ALLOW_CONNECTIONS false");
        try {
            asAdmin("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = 'shard_1'");
            send(waitingRoom, roomCreated(waitingRoom, PROVIDER_ON_SHARD_1, "Australia/Sydney", 5000, "USD", 2, null));
            send(roomCreated(PROVIDER_ON_SHARD_0, "Asia/Ho_Chi_Minh", 5000, "USD", 2, null));

            waitForAnswers(1);
            Thread.sleep(3000);   // longer than the 3 normal tries take
            assertThat(answers(waitingRoom)).isEmpty();
        } finally {
            asAdmin("ALTER DATABASE shard_1 ALLOW_CONNECTIONS true");
        }

        waitUntil(() -> answers(waitingRoom).size() == 1);
        assertThat(messages(waitingRoom, Topics.DEAD_LETTER)).isEmpty();
    }

    @Test
    void onlyOneCopyOfBookingSendsAtATime() throws Exception {
        try (Connection otherCopy = DriverManager.getConnection(shardUrl(0), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            otherCopy.setAutoCommit(false);
            otherCopy.createStatement().execute("SELECT pg_advisory_xact_lock(hashtext('booking.outbox-relay'))");
            send(roomCreated(PROVIDER_ON_SHARD_0, "Asia/Ho_Chi_Minh", 5000, "USD", 2, null));

            waitUntil(() -> savedRooms(0).size() == 1);
            Thread.sleep(1500);   // several turns of the relay
            assertThat(answers(roomId)).isEmpty();
            otherCopy.rollback();
        }
        waitForAnswers(1);
    }

    // ---------- Helpers ----------
    private static String shardUrl(int shard) {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/shard_" + shard;
    }

    private static void asAdmin(String sql) throws SQLException {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            admin.createStatement().execute(sql);
        }
    }

    private String roomCreated(UUID providerId, String timeZone, long nightlyPrice, String currency, int quantity, UUID packageId) {
        return roomCreated(roomId, providerId, timeZone, nightlyPrice, currency, quantity, packageId);
    }

    private static String roomCreated(UUID room, UUID providerId, String timeZone, long nightlyPrice, String currency, int quantity, UUID packageId) {
        return """
            {"type": "room.created", "eventId": "%s", "roomId": "%s", "providerId": "%s", "branchId": "%s", "cityId": "any",
             "timeZone": "%s", "nightlyPrice": %d, "currency": "%s", "startingQuantity": %d, "packageId": %s, "occurredAt": "%s"}
            """.formatted(UUID.randomUUID(), room, providerId, UUID.randomUUID(), timeZone, nightlyPrice, currency, quantity,
            packageId == null ? "null" : "\"" + packageId + "\"", OffsetDateTime.now());
    }

    private void send(String message) {
        send(roomId, message);
    }

    private void send(UUID key, String message) {
        kafkaTemplate.send(Topics.ROOM_EVENTS, key.toString(), message).join();
    }

    private List<SavedRoom> savedRooms(int shard) {
        return shardClients.get((short) shard)
            .sql("SELECT provider_id, time_zone, nightly_rate, currency, base_quantity, package_id, status FROM room WHERE room_id = ?")
            .param(roomId).query(SavedRoom.class).list();
    }

    private List<JsonNode> waitForAnswers(int count) {
        waitUntil(() -> answers(roomId).size() >= count);
        assertThat(answers(roomId)).hasSize(count);
        return answers(roomId);
    }

    private List<JsonNode> answers(UUID room) {
        return messages(room, Topics.ROOM_SELLABLE).stream().map(message -> jsonMapper.readTree(message.value())).toList();
    }

    private List<ConsumerRecord<String, String>> messages(String topic) {
        return messages(roomId, topic);
    }

    /** Every message about this room on the topic so far. */
    private static List<ConsumerRecord<String, String>> messages(UUID room, String topic) {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringDeserializer(), new StringDeserializer())) {
            List<TopicPartition> partitions = consumer.partitionsFor(topic).stream()
                .map(partition -> new TopicPartition(topic, partition.partition())).toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Map<TopicPartition, Long> end = consumer.endOffsets(partitions);
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            while (partitions.stream().anyMatch(partition -> consumer.position(partition) < end.get(partition))) {
                consumer.poll(Duration.ofMillis(200)).forEach(found::add);
            }
            return found.stream().filter(message -> room.toString().equals(message.key())).toList();
        }
    }

    private static void waitUntil(Supplier<Boolean> check) {
        Instant end = Instant.now().plus(WAIT);
        while (!check.get()) {
            assertThat(Instant.now()).as("Nothing happened within " + WAIT).isBefore(end);
            try {
                Thread.sleep(200);
            } catch (InterruptedException ex) {
                throw new AssertionError(ex);
            }
        }
    }
}
