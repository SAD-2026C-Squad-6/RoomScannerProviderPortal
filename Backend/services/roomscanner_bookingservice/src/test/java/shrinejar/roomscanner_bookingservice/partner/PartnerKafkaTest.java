package shrinejar.roomscanner_bookingservice.partner;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.kafka.ConfluentKafkaContainer;

import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A request of the Customer Portal end to end: over a real Kafka to its provider's shard, and the reply back. The
 * operation and its fields are this test's own, because the ones for quotes and bookings are not agreed yet.
 */
@TestPropertySource(properties = {
    "spring.kafka.listener.auto-startup=true",
    "spring.kafka.properties.security.protocol=PLAINTEXT"
})
class PartnerKafkaTest extends DatabaseTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @TestConfiguration
    static class TestOperation {

        @Bean
        PartnerRequestHandler testPrice(InventoryExternalApi inventoryExternalApi) {
            return new PartnerRequestHandler() {
                @Override
                public String operation() {
                    return "test.price";
                }

                @Override
                public short shardOf(JsonNode data) {
                    return ShardRouter.getDestinationShard(providerOf(data));
                }

                private UUID providerOf(JsonNode data) {
                    return UUID.fromString(data.get("provider").stringValue());
                }

                @Override
                public Object handle(short shardId, PartnerRequest request) {
                    LocalDate day = LocalDate.now().plusDays(3);
                    return inventoryExternalApi.createQuote(shardId, new StayRequest(providerOf(request.data()),
                        UUID.fromString(request.data().get("room").stringValue()), day, day.plusDays(1), 1, 1, 0, false));
                }
            };
        }
    }

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) throws Exception {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(Topics.ROOM_EVENTS, Topics.PARTNER_REQUESTS, Topics.PARTNER_REPLIES, Topics.PARTNER_ANSWERS, Topics.SHARD_0,
                Topics.SHARD_1, Topics.DEAD_LETTER).stream().map(name -> new NewTopic(name, 1, (short) 1)).toList()).all().get();
        }
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    private static String request(String messageId, String operation, UUID providerId, UUID roomId) {
        return """
            {"schemaVersion": "1.0", "messageId": "%s", "correlationId": "c-%s", "operation": "%s", "source": "sea:cp",
             "target": "sea:pp", "sentAt": "2026-12-28T03:00:00Z", "data": {"provider": "%s", "room": "%s"}}"""
            .formatted(messageId, messageId, operation, providerId, roomId);
    }

    // Everything on a topic, once it has this many messages
    private static List<ConsumerRecord<String, String>> waitFor(String topic, int count) {
        List<ConsumerRecord<String, String>> messages = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringDeserializer(), new StringDeserializer())) {
            TopicPartition partition = new TopicPartition(topic, 0);
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));
            Instant end = Instant.now().plus(WAIT);
            while (messages.size() < count && Instant.now().isBefore(end)) {
                consumer.poll(Duration.ofMillis(200)).forEach(messages::add);
            }
        }
        assertThat(messages).hasSize(count);
        return messages;
    }

    @Test
    void everyRequestGetsItsReplyAndARepeatedOneTheSameReply() {
        UUID room0 = saveRoom(0, PROVIDER_ON_SHARD_0, 1, null);
        UUID room1 = saveRoom(1, PROVIDER_ON_SHARD_1, 1, null);
        String forShard1 = request("m-1", "test.price", PROVIDER_ON_SHARD_1, room1);

        kafkaTemplate.send(Topics.PARTNER_REQUESTS, request("m-0", "catalogue.search", PROVIDER_ON_SHARD_1, room1));   // not ours
        kafkaTemplate.send(Topics.PARTNER_REQUESTS, forShard1);
        waitFor(Topics.PARTNER_REPLIES, 1);
        kafkaTemplate.send(Topics.PARTNER_REQUESTS, forShard1);
        waitFor(Topics.PARTNER_REPLIES, 2);
        kafkaTemplate.send(Topics.PARTNER_REQUESTS, request("m-2", "test.price", PROVIDER_ON_SHARD_0, room0));
        waitFor(Topics.PARTNER_REPLIES, 3);
        kafkaTemplate.send(Topics.PARTNER_REQUESTS, request("m-3", "test.price", PROVIDER_ON_SHARD_0, UUID.randomUUID()));

        List<ConsumerRecord<String, String>> replies = waitFor(Topics.PARTNER_REPLIES, 4);
        assertThat(replies).extracting(ConsumerRecord::key).containsExactly("c-m-1", "c-m-1", "c-m-2", "c-m-3");
        assertThat(replies.get(1).value()).isEqualTo(replies.get(0).value());

        JsonNode reply = jsonMapper.readTree(replies.get(0).value());
        assertThat(reply.get("ok").booleanValue()).isTrue();
        assertThat(reply.get("data").get("totalAmount").longValue()).isEqualTo(10_005);
        assertThat(db(1).sql("SELECT count(*) FROM quote WHERE room_id = :roomId").param("roomId", room1).query(Long.class).single())
            .isEqualTo(1);
        assertThat(db(0).sql("SELECT count(*) FROM quote WHERE room_id = :roomId").param("roomId", room0).query(Long.class).single())
            .isEqualTo(1);
        assertThat(jsonMapper.readTree(replies.get(3).value()).get("error").get("code").stringValue()).isEqualTo("NOT_FOUND");
    }
}
