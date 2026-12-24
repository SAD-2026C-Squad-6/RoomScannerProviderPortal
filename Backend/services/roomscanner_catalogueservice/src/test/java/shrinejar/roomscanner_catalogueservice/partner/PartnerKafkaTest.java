package shrinejar.roomscanner_catalogueservice.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.IntStream;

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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.shared.event.Topics;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Both directions on a real Kafka, with this test playing the Customer Portal. Skipped when Docker is not running. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=false",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.listener.auto-startup=true",
    "app.partner.reply-waits=3s,500ms,500ms,500ms"   // the agreed ones would take 18 seconds
})
class PartnerKafkaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration WAIT = Duration.ofSeconds(30);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    // Like the team's Kafka, it does not create topics by itself
    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    private static KafkaProducer<String, String> cpProducer;
    private static Thread cp;
    private static volatile boolean stopped;
    private static final Queue<JsonNode> CP_RECEIVED = new ConcurrentLinkedQueue<>();       // on cp.requests
    private static final Queue<JsonNode> CP_GOT_REPLIES = new ConcurrentLinkedQueue<>();    // on pp.responses

    @Autowired
    private PartnerClient partnerClient;

    @Autowired
    private KafkaListenerEndpointRegistry listeners;

    @Value("${app.partner.requests-out}")
    private String requestsOut;

    @TestConfiguration
    static class Handlers {

        @Bean
        PartnerRequestHandler echo() {
            return new PartnerRequestHandler() {
                @Override
                public String operation() {
                    return "test.echo";
                }

                @Override
                public Object handle(PartnerRequest request) {
                    return Map.of("said", request.data().get("say"));
                }
            };
        }
    }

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
        cpProducer = new KafkaProducer<>(Map.of("bootstrap.servers", KAFKA.getBootstrapServers(),
            "key.serializer", StringSerializer.class.getName(), "value.serializer", StringSerializer.class.getName()));
        cp = Thread.ofPlatform().daemon().start(PartnerKafkaTest::playCp);
    }

    @AfterAll
    static void stopCp() throws Exception {
        stopped = true;
        cp.join(5000);
        cpProducer.close();
    }

    /** Answers our requests by operation: test.silent never, test.second only the second time, test.refuse with an error. */
    private static void playCp() {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
            "bootstrap.servers", KAFKA.getBootstrapServers(), "group.id", "cp", "auto.offset.reset", "earliest",
            "key.deserializer", StringDeserializer.class.getName(), "value.deserializer", StringDeserializer.class.getName()))) {
            consumer.subscribe(List.of("cp.requests", "pp.responses"));
            while (!stopped) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(100))) {
                    JsonNode message = JSON.readTree(record.value());
                    if (record.topic().equals("pp.responses")) {
                        CP_GOT_REPLIES.add(message);
                        continue;
                    }
                    CP_RECEIVED.add(message);
                    String operation = message.get("operation").stringValue();
                    boolean silent = operation.equals("test.silent")
                        || operation.equals("test.second") && received(message.get("messageId")) < 2;
                    if (!silent) {
                        cpProducer.send(new ProducerRecord<>("cp.responses", replyTo(message, operation)));
                    }
                }
            }
        }
    }

    private static long received(JsonNode messageId) {
        return CP_RECEIVED.stream().filter(message -> message.get("messageId").equals(messageId)).count();
    }

    private static String replyTo(JsonNode request, String operation) {
        ObjectNode reply = JSON.createObjectNode();
        reply.set("correlationId", request.get("correlationId"));
        reply.put("operation", operation);
        reply.put("ok", !operation.equals("test.refuse"));
        if (operation.equals("test.refuse")) {
            reply.putObject("error").put("code", "INVALID_PROVIDER_ID").put("message", "Not a UUID");
        } else {
            reply.set("data", request.get("data"));
        }
        return reply.toString();
    }

    @BeforeEach
    void waitForTheReplyListener() throws InterruptedException {
        eventually(() -> !listeners.getListenerContainer("partner-replies").getAssignedPartitions().isEmpty());
    }

    private static void eventually(java.util.function.BooleanSupplier check) throws InterruptedException {
        Instant end = Instant.now().plus(WAIT);
        while (!check.getAsBoolean()) {
            assertThat(Instant.now()).as("still waiting after " + WAIT).isBefore(end);
            Thread.sleep(100);
        }
    }

    @Test
    void asksCpAndGetsTheAnswer() {
        assertThat(partnerClient.ask("test.echo", "k", Map.of("n", 1)).get("n").intValue()).isEqualTo(1);
    }

    @Test
    void givesEveryCallerItsOwnAnswer() {
        List<CompletableFuture<Integer>> answers = IntStream.range(0, 10)
            .mapToObj(n -> CompletableFuture.supplyAsync(
                () -> partnerClient.ask("test.echo", "k", Map.of("n", n)).get("n").intValue(), Thread.ofVirtual()::start))
            .toList();

        assertThat(answers.stream().map(CompletableFuture::join).toList())
            .containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 8, 9);
    }

    @Test
    void getsTheAnswerToAResend() {
        assertThat(partnerClient.ask("test.second", "k", Map.of("n", 2)).get("n").intValue()).isEqualTo(2);
    }

    @Test
    void passesOnCpsError() {
        assertThatThrownBy(() -> partnerClient.ask("test.refuse", "k", Map.of()))
            .isInstanceOfSatisfying(PartnerException.class, ex -> assertThat(ex.error().code()).isEqualTo("INVALID_PROVIDER_ID"));
    }

    @Test
    void givesUpOnASilentCpAfterThreeResends() throws Exception {
        assertThatThrownBy(() -> partnerClient.ask("test.silent", "k", Map.of())).isInstanceOf(PartnerUnavailableException.class);

        eventually(() -> silent().size() == 4);
        assertThat(silent()).containsOnly(silent().getFirst());   // the same message every time, sentAt included
    }

    private static List<JsonNode> silent() {
        return CP_RECEIVED.stream().filter(message -> message.get("operation").stringValue().equals("test.silent")).toList();
    }

    @Test
    void answersCpAndSkipsBookingsRequest() throws Exception {
        String booking = UUID.randomUUID().toString();
        String ours = UUID.randomUUID().toString();

        cpProducer.send(new ProducerRecord<>("pp.requests", request("booking.create", booking))).get();
        cpProducer.send(new ProducerRecord<>("pp.requests", request("test.echo", ours))).get();

        eventually(() -> CP_GOT_REPLIES.stream().anyMatch(reply -> correlationId(reply).equals(ours)));
        JsonNode reply = CP_GOT_REPLIES.stream().filter(message -> correlationId(message).equals(ours)).findFirst().orElseThrow();
        assertThat(reply.get("ok").booleanValue()).isTrue();
        assertThat(reply.get("data").get("said").stringValue()).isEqualTo("hello");
        assertThat(CP_GOT_REPLIES).noneMatch(message -> correlationId(message).equals(booking));
    }

    private static String correlationId(JsonNode message) {
        return message.get("correlationId").stringValue();
    }

    private static String request(String operation, String correlationId) {
        return """
            {"schemaVersion": "1.0", "messageId": "%s", "correlationId": "%s", "operation": "%s", "source": "sea:cp",
             "target": "sea:pp", "sentAt": "2026-12-24T03:00:00Z", "data": {"say": "hello"}}"""
            .formatted(UUID.randomUUID(), correlationId, operation);
    }

    /** The real settings, which the other tests shorten: what the two teams agreed. */
    @Test
    void theAgreedTopicsAndWaitsAreConfigured() throws Exception {
        var settings = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

        assertThat(List.of(settings.getProperty("app.partner.reply-waits").split(",")).stream().map(DurationStyle::detectAndParse))
            .containsExactly(Duration.ofSeconds(5), Duration.ofSeconds(1), Duration.ofSeconds(3), Duration.ofSeconds(9));
        assertThat(requestsOut).isEqualTo("cp.requests");
        assertThat(settings).containsEntry("app.partner.requests-in", "pp.requests")
            .containsEntry("app.partner.replies-out", "pp.responses").containsEntry("app.partner.replies-in", "cp.responses");
    }
}
