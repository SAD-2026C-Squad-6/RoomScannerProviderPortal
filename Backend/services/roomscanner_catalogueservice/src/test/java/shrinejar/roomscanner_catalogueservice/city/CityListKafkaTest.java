package shrinejar.roomscanner_catalogueservice.city;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.shared.event.Topics;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** CP asks for the city list on a real Kafka and gets the seeded cities. Skipped when Docker is not running. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=false",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.listener.auto-startup=true"
})
class CityListKafkaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration WAIT = Duration.ofSeconds(60);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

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
            admin.createTopics(List.of("pp.requests", "pp.responses", "cp.requests", "cp.responses",
                Topics.PROFILE_CHANGED, Topics.DEAD_LETTER).stream().map(name -> new NewTopic(name, 1, (short) 1)).toList()).all().get();
        }
    }

    @Test
    void repliesWithEveryCityOfVietnamAndAustralia() throws Exception {
        JsonNode reply = ask("""
            {"schemaVersion": "1.0", "messageId": "m-1", "correlationId": "c-1", "operation": "catalogue.cities.list",
             "source": "sea:cp", "target": "sea:pp", "sentAt": "2026-12-24T03:00:00Z", "data": null}""");

        assertThat(reply.get("correlationId").stringValue()).isEqualTo("c-1");
        assertThat(reply.get("ok").booleanValue()).isTrue();
        List<JsonNode> cities = reply.get("data").get("cities").valueStream().toList();
        assertThat(cities).hasSize(20)
            .allSatisfy(city -> assertThat(city.propertyNames()).containsExactlyInAnyOrder("cityId", "name", "countryCode", "timeZone"))
            .allSatisfy(city -> assertThat(city.get("cityId").stringValue()).startsWith(city.get("countryCode").stringValue() + "-"))
            .allSatisfy(city -> assertThat(ZoneId.getAvailableZoneIds()).contains(city.get("timeZone").stringValue()));
        assertThat(cities).extracting(city -> city.get("countryCode").stringValue()).containsOnly("VN", "AU");
        assertThat(cities).extracting(city -> city.get("cityId").stringValue()).doesNotHaveDuplicates()
            .contains("VN-HCM", "VN-VTR", "AU-SYD", "AU-MEL");
    }

    private static JsonNode ask(String request) throws Exception {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
                 "bootstrap.servers", KAFKA.getBootstrapServers(),
                 "key.serializer", StringSerializer.class.getName(), "value.serializer", StringSerializer.class.getName()));
             KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                 "bootstrap.servers", KAFKA.getBootstrapServers(), "group.id", "cp", "auto.offset.reset", "earliest",
                 "key.deserializer", StringDeserializer.class.getName(), "value.deserializer", StringDeserializer.class.getName()))) {
            producer.send(new ProducerRecord<>("pp.requests", "c-1", request)).get();
            consumer.subscribe(List.of("pp.responses"));
            Instant end = Instant.now().plus(WAIT);
            while (Instant.now().isBefore(end)) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                    return JSON.readTree(record.value());
                }
            }
        }
        throw new AssertionError("no reply after " + WAIT);
    }
}
