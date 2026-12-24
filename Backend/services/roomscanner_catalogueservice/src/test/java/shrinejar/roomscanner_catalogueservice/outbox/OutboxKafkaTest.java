package shrinejar.roomscanner_catalogueservice.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The outbox from saved event to Kafka message, on a real PostgreSQL and Kafka. Each test calls the relay itself;
 * the schedule is set too long to run in between. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=true",
    "spring.kafka.listener.auto-startup=false",
    "app.outbox.relay-delay-ms=3600000",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.producer.properties.max.block.ms=2000"
})
class OutboxKafkaTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    // Like the team's Kafka, it does not create topics by itself
    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    @Autowired
    private OutboxExternalApi outboxExternalApi;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private JdbcClient db;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final String topic = "test." + UUID.randomUUID();   // a new one per test

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @BeforeEach
    void emptyOutbox() {
        db.sql("DELETE FROM outbox_event").update();
    }

    private void createTopic() throws Exception {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(topic, 3, (short) 1))).all().get();
        }
    }

    private void save(String key, String type) {
        inTransaction(() -> outboxExternalApi.record(topic, key, Map.of("type", type)));
    }

    private void inTransaction(Runnable work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> work.run());
    }

    private int unpublished() {
        return db.sql("SELECT count(*) FROM outbox_event WHERE published_at IS NULL").query(Integer.class).single();
    }

    /** Every message on the topic so far. */
    private List<ConsumerRecord<String, String>> messages() {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(
                Map.of("bootstrap.servers", KAFKA.getBootstrapServers(), "group.id", UUID.randomUUID().toString(),
                    "auto.offset.reset", "earliest"),
                new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            long end = System.nanoTime() + Duration.ofSeconds(6).toNanos();
            while (System.nanoTime() < end) {
                consumer.poll(Duration.ofMillis(500)).forEach(found::add);
            }
            return found;
        }
    }

    private List<String> types(String key) {
        return messages().stream().filter(message -> message.key().equals(key)).map(message -> json(message).get("type").asString()).toList();
    }

    private JsonNode json(ConsumerRecord<String, String> message) {
        return jsonMapper.readTree(message.value());
    }

    @Test
    void publishesEachEventOnceWithItsKeyAndEventId() throws Exception {
        createTopic();
        save("room-1", "room.created");
        String eventId = db.sql("SELECT event_id FROM outbox_event").query(UUID.class).single().toString();

        relay.publishPending();
        relay.publishPending();

        assertThat(messages()).singleElement().satisfies(message -> {
            assertThat(message.key()).isEqualTo("room-1");
            assertThat(json(message).get("type").asString()).isEqualTo("room.created");
            assertThat(json(message).get("eventId").asString()).isEqualTo(eventId);
        });
        assertThat(unpublished()).isZero();
    }

    @Test
    void keepsTheOrderEventsWereWrittenInEvenIfTheirTimesDisagree() throws Exception {
        createTopic();
        save("room-1", "first");
        save("room-1", "second");
        save("room-1", "third");
        // The transaction that wrote "third" started before the others, so its created_at is the earliest
        db.sql("UPDATE outbox_event SET created_at = now() - interval '1 minute' WHERE payload ->> 'type' = 'third'").update();

        relay.publishPending();

        assertThat(types("room-1")).containsExactly("first", "second", "third");
    }

    @Test
    void waitsWhileAnotherInstanceHoldsTheLock() throws Exception {
        createTopic();
        save("room-1", "room.created");

        inTransaction(() -> {
            assertThat(outboxRepository.tryLockRelay()).isTrue();
            Thread otherInstance = Thread.startVirtualThread(relay::publishPending);
            assertThat(finished(otherInstance)).isTrue();
        });
        assertThat(unpublished()).isEqualTo(1);

        relay.publishPending();   // the lock is free again
        assertThat(unpublished()).isZero();
    }

    @Test
    void holdsTheLockWhileItIsSending() throws Exception {
        save("room-1", "room.created");   // the topic does not exist, so the send keeps the relay busy for 2 seconds
        Thread publishing = Thread.startVirtualThread(relay::publishPending);

        boolean locked = false;
        while (!locked && publishing.isAlive()) {
            locked = db.sql("""
                SELECT EXISTS (SELECT 1 FROM pg_locks lock JOIN pg_stat_activity session USING (pid)
                               WHERE lock.locktype = 'advisory' AND session.state = 'idle in transaction')
                """).query(Boolean.class).single();
        }

        assertThat(locked).isTrue();
        assertThat(finished(publishing)).isTrue();
    }

    @Test
    void keepsAnEventKafkaRefusesAndPublishesItLater() throws Exception {
        save("room-1", "room.created");

        relay.publishPending();   // the topic does not exist yet
        assertThat(unpublished()).isEqualTo(1);

        createTopic();
        relay.publishPending();
        assertThat(types("room-1")).containsExactly("room.created");
        assertThat(unpublished()).isZero();
    }

    private static boolean finished(Thread thread) {
        try {
            return thread.join(Duration.ofSeconds(20));
        } catch (InterruptedException ex) {
            throw new AssertionError(ex);
        }
    }
}
