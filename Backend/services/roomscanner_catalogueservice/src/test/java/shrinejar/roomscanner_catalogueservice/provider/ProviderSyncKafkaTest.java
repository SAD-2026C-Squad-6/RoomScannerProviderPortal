package shrinejar.roomscanner_catalogueservice.provider;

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
import shrinejar.roomscanner_catalogueservice.provider.dto.ProviderSummary;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

/**
 * B1 end to end: Account's message on a real Kafka, the Provider Summary on a real PostgreSQL, and a message that
 * can never work set aside on the dead-letter topic. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=false",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.listener.auto-startup=true",
    "app.kafka.retry.interval-ms=100"
})
class ProviderSyncKafkaTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    // Like the team's Kafka, it does not create topics by itself
    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    @Autowired
    private ProviderSummaryRepository providerSummaryRepository;

    @Autowired
    private SearchExternalApi searchExternalApi;

    @Autowired
    private JdbcClient db;

    private final Logger attentionLogger = (Logger) LoggerFactory.getLogger("ATTENTION");
    private final ListAppender<ILoggingEvent> attention = new ListAppender<>();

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
            admin.createTopics(List.of(new NewTopic(Topics.PROFILE_CHANGED, 3, (short) 1),
                new NewTopic(Topics.DEAD_LETTER, 3, (short) 1))).all().get();
        }
    }

    @BeforeEach
    void listenToAttention() {
        attention.start();
        attentionLogger.addAppender(attention);
    }

    @AfterEach
    void stopListening() {
        attentionLogger.detachAppender(attention);
    }

    private static void send(UUID providerId, String json) throws Exception {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
            "bootstrap.servers", KAFKA.getBootstrapServers(),
            "key.serializer", StringSerializer.class.getName(),
            "value.serializer", StringSerializer.class.getName()))) {
            producer.send(new ProducerRecord<>(Topics.PROFILE_CHANGED, providerId.toString(), json)).get();
        }
    }

    private static String profile(UUID providerId, String name, String type, long version) {
        return """
            {"providerId": "%s", "companyName": "%s", "providerType": "%s", "logoUrl": "https://cdn.example/%s.png",
             "version": %d, "email": "owner@example.com", "phone": "+84901234567", "country": "VN", "address": "1 Le Loi"}
            """.formatted(providerId, name, type, version, version);
    }

    /** Polls until the value is there, as the listener works on its own thread. */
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
    void keepsTheNewestProfileWhateverOrderTheMessagesArriveIn() throws Exception {
        UUID providerId = UUID.randomUUID();

        send(providerId, profile(providerId, "Saigon River Boutique", "HOTEL", 2));
        send(providerId, profile(providerId, "Old name", "HOMESTAY", 1));   // late: older than the stored one
        send(providerId, profile(providerId, "Saigon River Boutique", "RESORT", 3));

        ProviderSummary stored = eventually(() -> providerSummaryRepository.findById(providerId)
            .filter(summary -> summary.version() == 3));
        assertThat(stored).isEqualTo(new ProviderSummary(providerId, "Saigon River Boutique", ProviderType.RESORT,
            "https://cdn.example/3.png", 3));
    }

    @Test
    void storesOnlyPublicFields() {
        List<String> columns = db.sql("SELECT column_name FROM information_schema.columns WHERE table_name = 'provider_summary'")
            .query(String.class).list();

        assertThat(columns).isNotEmpty().noneMatch(column ->
            column.contains("email") || column.contains("phone") || column.contains("country") || column.contains("address"));
    }

    @Test
    void aProviderAppearsInSearchOnceItsProfileArrives() throws Exception {
        UUID providerId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        UUID roomId = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, 'VN-VTR', 'B', 'A')")
            .params(branchId, providerId).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)").params(roomId, branchId, providerId).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, 'Twin', 'SINGLE_TWIN', 2, 'ACTIVE')")
            .param(roomId).update();
        SearchQuery inVietTri = new SearchQuery("VN-VTR", providerId, null, Set.of(), Set.of(), Set.of());
        assertThat(searchExternalApi.search(inVietTri)).isEmpty();

        send(providerId, profile(providerId, "Hung Temple Hotel", "HOTEL", 1));

        assertThat(eventually(() -> searchExternalApi.search(inVietTri).stream().findFirst()).companyName())
            .isEqualTo("Hung Temple Hotel");
    }

    @Test
    void setsABrokenMessageAsideRaisesDlqMessageAndKeepsGoing() throws Exception {
        UUID broken = UUID.randomUUID();
        UUID next = UUID.randomUUID();

        send(broken, "{\"providerId\": \"" + broken + "\", \"companyName\": \"No type\", \"version\": 1}");
        send(next, profile(next, "Bondi Coast Suites", "RESORT", 1));

        // The message behind it is not blocked
        eventually(() -> providerSummaryRepository.findById(next));
        assertThat(providerSummaryRepository.findById(broken)).isEmpty();

        ConsumerRecord<String, String> setAside = eventually(() -> deadLetters().stream()
            .filter(record -> broken.toString().equals(record.key())).findFirst());
        assertThat(setAside.value()).contains("No type");
        assertThat(new String(setAside.headers().lastHeader("kafka_dlt-original-topic").value())).isEqualTo(Topics.PROFILE_CHANGED);
        assertThat(attention.list).anySatisfy(line -> assertThat(line.getFormattedMessage())
            .startsWith("DLQ_MESSAGE").contains(broken.toString(), "providerType"));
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
