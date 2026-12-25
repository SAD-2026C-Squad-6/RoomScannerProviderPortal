package shrinejar.roomscanner_catalogueservice.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.shared.event.Topics;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** GET /ratings over a real Kafka, with this test playing the Customer Portal. Skipped when Docker is not running. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
    "app.outbox.relay-enabled=false",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.listener.auto-startup=true",
    "app.partner.reply-waits=3s,500ms,500ms,500ms"   // the agreed ones would take 18 seconds
})
@AutoConfigureMockMvc
class RatingKafkaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration WAIT = Duration.ofSeconds(30);

    private static final String SILENT = "00000000-0000-0000-0000-000000000000";   // CP never answers about this provider

    // The example of the API contract on SwaggerHub
    private static final String STATISTICS = """
        {"providerId": "d62fcc9a-b1cf-45b0-af13-51c92923ad76",
         "overall": {"average": 4.5, "count": 2},
         "subcategories": {
           "service": {"average": 4.5, "count": 2, "feedback": [
             {"optionCode": "PROMPT_SERVICE", "label": "Prompt service", "count": 1, "percent": 50, "starGroup": "STARS_4_5"}]},
           "friendliness": {"average": 4.5, "count": 2, "feedback": []},
           "room": {"average": 4.5, "count": 2, "feedback": []}},
         "totalReviews": 2,
         "comments": [{"reviewId": "review-1842", "overallStars": 5, "comment": "Quiet room and a quick check-in.",
           "createdAt": "2026-12-11T04:30:00Z"}],
         "commentsCursor": null}""";
    private static final String PROVIDER = JSON.readTree(STATISTICS).get("providerId").stringValue();

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    private static final Queue<JsonNode> CP_RECEIVED = new ConcurrentLinkedQueue<>();
    private static Thread cp;
    private static volatile boolean stopped;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private KafkaListenerEndpointRegistry listeners;

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @BeforeAll
    static void startCp() throws Exception {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of("pp.requests", "pp.responses", "cp.requests", "cp.responses",
                Topics.PROFILE_CHANGED, Topics.DEAD_LETTER).stream().map(name -> new NewTopic(name, 1, (short) 1)).toList()).all().get();
        }
        cp = Thread.ofPlatform().daemon().start(RatingKafkaTest::playCp);
    }

    @AfterAll
    static void stopCp() throws Exception {
        stopped = true;
        cp.join(5000);
    }

    private static void playCp() {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
                 "bootstrap.servers", KAFKA.getBootstrapServers(),
                 "key.serializer", StringSerializer.class.getName(), "value.serializer", StringSerializer.class.getName()));
             KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                 "bootstrap.servers", KAFKA.getBootstrapServers(), "group.id", "cp", "auto.offset.reset", "earliest",
                 "key.deserializer", StringDeserializer.class.getName(), "value.deserializer", StringDeserializer.class.getName()))) {
            consumer.subscribe(List.of("cp.requests"));
            while (!stopped) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(100))) {
                    JsonNode request = JSON.readTree(record.value());
                    CP_RECEIVED.add(request);
                    if (!record.key().equals(SILENT)) {
                        producer.send(new ProducerRecord<>("cp.responses", replyTo(request)));
                    }
                }
            }
        }
    }

    private static String replyTo(JsonNode request) {
        ObjectNode reply = JSON.createObjectNode();
        reply.set("correlationId", request.get("correlationId"));
        reply.set("operation", request.get("operation"));
        reply.put("ok", true);
        reply.set("data", JSON.readTree(STATISTICS));
        reply.putNull("error");
        return reply.toString();
    }

    @BeforeEach
    void waitForTheReplyListener() throws InterruptedException {
        Instant end = Instant.now().plus(WAIT);
        while (listeners.getListenerContainer("partner-replies").getAssignedPartitions().isEmpty()) {
            assertThat(Instant.now()).as("still waiting after " + WAIT).isBefore(end);
            Thread.sleep(100);
        }
    }

    private MockHttpServletResponse ratings(String provider, String query) throws Exception {
        return mockMvc.perform(get("/api/v1/ratings" + query).header(ProviderIdHeader.NAME, UUID.fromString(provider)))
            .andReturn().getResponse();
    }

    @Test
    void showsCpsFiguresUnchanged() throws Exception {
        MockHttpServletResponse response = ratings(PROVIDER, "?scope=OVERALL");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(response.getContentAsString())).isEqualTo(JSON.readTree(STATISTICS));
        JsonNode request = CP_RECEIVED.stream().filter(sent -> providerOf(sent).equals(PROVIDER)).findFirst().orElseThrow();
        assertThat(request.get("operation").stringValue()).isEqualTo("rating.stats.get");
        assertThat(request.get("data")).isEqualTo(JSON.readTree("{\"providerId\": \"" + PROVIDER + "\", \"scope\": [\"OVERALL\"]}"));
    }

    @Test
    void answers503WhenCpStaysSilent() throws Exception {
        MockHttpServletResponse response = ratings(SILENT, "");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(JSON.readTree(response.getContentAsString()).get("code").stringValue()).isEqualTo("RATINGS_UNAVAILABLE");
    }

    private static String providerOf(JsonNode request) {
        return request.get("data").get("providerId").stringValue();
    }
}
