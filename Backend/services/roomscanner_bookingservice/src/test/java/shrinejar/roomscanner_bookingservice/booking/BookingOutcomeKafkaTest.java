package shrinejar.roomscanner_bookingservice.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingOrder;
import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;
import shrinejar.roomscanner_bookingservice.booking.model.BookingModel;
import shrinejar.roomscanner_bookingservice.inventory.InventoryExternalApi;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.shared.dto.Money;
import shrinejar.roomscanner_bookingservice.shared.event.Topics;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * An approval reaches the Customer Portal, a customer's cancellation reaches us and the money goes back, end to end: over
 * a real Kafka, with a test that plays CP and Stripe. The waits are short, and it stops after 4 sends. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "eureka.client.enabled=false",
    "spring.data.redis.password=not-used",
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "app.outcome.first-waits=3s,500ms",
    "app.outcome.later-wait=700ms",
    "app.outcome.max-sends=4",
    "app.outcome.check-delay-ms=100",
    "app.payout.check-delay-ms=100",
    "app.stripe.secret-key=sk_test_fake",
    "app.stripe.returns-account=acct_returns",
    "app.read-model.writer-enabled=false"
})
class BookingOutcomeKafkaTest {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final long LONGER_THAN_ALL_WAITS_MS = 5_000;
    private static final UUID PROVIDER_ON_SHARD_0 = UUID.fromString("9daf4ec4-f022-5c60-857c-7075316d9512");   // bucket 3
    private static final UUID PROVIDER_ON_SHARD_1 = UUID.fromString("7e9b81f4-2b89-4888-acc1-923a5d5261b2");   // bucket 52

    // Both shards are databases in one PostgreSQL, which saves memory
    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    // Like the team's Kafka, it does not create topics by itself
    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    // Like Stripe: one transfer per Idempotency-Key, however often it is asked
    private static final HttpServer STRIPE = startStripe();
    private static final Map<String, String> TRANSFERS = new ConcurrentHashMap<>();   // by order
    private static final List<String> ASKED = new CopyOnWriteArrayList<>();           // the order of every request
    private static volatile int stripeStatus = 200;

    @Autowired
    @Qualifier("bookingDBClients")
    private Map<Short, JdbcClient> shardClients;

    @Autowired
    private BookingInternalApi bookingInternalApi;

    @Autowired
    private ReceptionInternalApi receptionInternalApi;

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    private final String cpOrderId = UUID.randomUUID().toString();
    private final Logger attentionLogger = (Logger) LoggerFactory.getLogger("ATTENTION");
    private final ListAppender<ILoggingEvent> attention = new ListAppender<>();

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("app.db.shard-urls[0]", () -> shardUrl(0));
        registry.add("app.db.shard-urls[1]", () -> shardUrl(1));
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("app.stripe.api-url", () -> "http://localhost:" + STRIPE.getAddress().getPort());
    }

    @BeforeAll
    static void createShardsAndTopics() throws Exception {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            admin.createStatement().execute("CREATE DATABASE shard_0");
            admin.createStatement().execute("CREATE DATABASE shard_1");
        }
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(Topics.BOOKING_OUTCOMES, Topics.PAYOUT_STATUS, Topics.PARTNER_ANSWERS, Topics.PARTNER_REQUESTS,
                Topics.PARTNER_REPLIES, Topics.ROOM_EVENTS, Topics.SHARD_0, Topics.SHARD_1, Topics.DEAD_LETTER).stream().map(name -> new NewTopic(name, 1, (short) 1)).toList()).all().get();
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
        stripeStatus = 200;
    }

    @AfterAll
    static void stopStripe() {
        STRIPE.stop(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"9daf4ec4-f022-5c60-857c-7075316d9512", "7e9b81f4-2b89-4888-acc1-923a5d5261b2"})
    void cpGetsTheApprovalAsTheContractHasItAndOnceItConfirmsNothingMoreIsSent(UUID providerId) throws Exception {
        BookingModel booking = approve(providerId);

        JsonNode message = jsonMapper.readTree(waitForSends(1).getFirst());
        String outcomeId = message.get("correlationId").asString();
        assertThat(message.propertyNames()).containsExactlyInAnyOrder(
            "schemaVersion", "messageId", "correlationId", "operation", "source", "target", "sentAt", "data");
        assertThat(message.get("schemaVersion").asString()).isEqualTo("1.0");
        assertThat(message.get("operation").asString()).isEqualTo("booking.outcome.record");
        assertThat(message.get("source").asString()).isEqualTo("sea:pp");
        assertThat(message.get("target").asString()).isEqualTo("sea:cp");
        assertThat(message.get("sentAt").asString()).endsWith("Z");
        String occurredAt = message.get("data").get("occurredAt").asString();
        assertThat(Instant.parse(occurredAt)).isBetween(Instant.now().minusSeconds(60), Instant.now());
        assertThat(message.get("data")).isEqualTo(jsonMapper.readTree("""
            {"outcomeId": "%s", "bookingRef": "%s", "cpOrderId": "%s", "version": 2, "bookingStatus": "CONFIRMED",
             "cancelledBy": null, "rejectionReason": null, "originalPaymentRef": "%s", "occurredAt": "%s"}
            """.formatted(outcomeId, ShardedId.of(providerId, booking.bookingId()), cpOrderId, booking.paymentReference(), occurredAt)));

        answer(outcomeId, "\"ok\": true, \"data\": {\"recorded\": true, \"duplicate\": false}, \"error\": null");

        waitUntil(() -> isConfirmed(providerId, outcomeId));
        Thread.sleep(LONGER_THAN_ALL_WAITS_MS);
        assertThat(sends()).hasSize(1);
        assertThat(attention.list).isEmpty();
    }

    @Test
    void withoutAnAnswerTheSameMessageIsSentAgainUntilAPersonIsToldAndALateAnswerStillCounts() throws Exception {
        approve(PROVIDER_ON_SHARD_1);
        waitForSends(1);
        // Neither of these is an answer to it
        kafkaTemplate.send(Topics.PARTNER_ANSWERS, "x", "not json").join();
        kafkaTemplate.send(Topics.PARTNER_ANSWERS, "x", "{\"operation\": \"rating.stats.get\", \"correlationId\": \"x\", \"ok\": true}").join();

        waitUntil(() -> !attention.list.isEmpty());

        List<String> sends = sends();
        assertThat(sends).hasSize(4);
        assertThat(sends.stream().distinct()).hasSize(1);
        assertThat(attention.list).singleElement().satisfies(line ->
            assertThat(line.getFormattedMessage()).startsWith("OUTCOME_NOT_CONFIRMED").contains(cpOrderId, "after 4 sends"));
        assertThat(messages(Topics.DEAD_LETTER)).isEmpty();

        String outcomeId = jsonMapper.readTree(sends.getFirst()).get("correlationId").asString();
        answer(outcomeId, "\"ok\": true, \"data\": {\"recorded\": true, \"duplicate\": true}, \"error\": null");
        waitUntil(() -> isConfirmed(PROVIDER_ON_SHARD_1, outcomeId));
    }

    @Test
    void whenCpRefusesItAPersonIsToldAtOnceAndNothingMoreIsSent() throws Exception {
        approve(PROVIDER_ON_SHARD_0);
        String outcomeId = jsonMapper.readTree(waitForSends(1).getFirst()).get("correlationId").asString();

        answer(outcomeId, "\"ok\": false, \"data\": null, \"error\": {\"code\": \"NOT_FOUND\", \"message\": \"No such order\", \"details\": []}");

        waitUntil(() -> !attention.list.isEmpty());
        assertThat(attention.list.getFirst().getFormattedMessage()).startsWith("OUTCOME_NOT_CONFIRMED").contains(outcomeId, "NOT_FOUND");
        int sent = sends().size();
        Thread.sleep(LONGER_THAN_ALL_WAITS_MS);
        assertThat(sends()).hasSize(sent);
        assertThat(attention.list).hasSize(1);
        assertThat(isConfirmed(PROVIDER_ON_SHARD_0, outcomeId)).isFalse();
    }

    @Test
    void onlyOneCopyOfBookingSendsAtATime() throws Exception {
        try (Connection otherCopy = DriverManager.getConnection(shardUrl(0), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            otherCopy.setAutoCommit(false);
            otherCopy.createStatement().execute("SELECT pg_advisory_xact_lock(hashtext('booking.outcome-sender'))");
            approve(PROVIDER_ON_SHARD_0);

            Thread.sleep(1500);   // several turns of the sender
            assertThat(sends()).isEmpty();
            otherCopy.rollback();
        }
        String outcomeId = jsonMapper.readTree(waitForSends(1).getFirst()).get("correlationId").asString();
        answer(outcomeId, "\"ok\": true, \"data\": {\"recorded\": true, \"duplicate\": false}, \"error\": null");
        waitUntil(() -> isConfirmed(PROVIDER_ON_SHARD_0, outcomeId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"9daf4ec4-f022-5c60-857c-7075316d9512", "7e9b81f4-2b89-4888-acc1-923a5d5261b2"})
    void theCustomerCancelsTheApprovedStayAndTheSameRequestAgainGetsTheSameReply(UUID providerId) throws Exception {
        BookingModel booking = approve(providerId);
        String outcomeId = jsonMapper.readTree(waitForSends(1).getFirst()).get("correlationId").asString();
        answer(outcomeId, "\"ok\": true, \"data\": {\"recorded\": true, \"duplicate\": false}, \"error\": null");
        waitUntil(() -> isConfirmed(providerId, outcomeId));
        String bookingRef = ShardedId.of(providerId, booking.bookingId()).toString();

        askToCancel("m-1", bookingRef);
        waitUntil(() -> replies().size() == 1);
        askToCancel("m-1", bookingRef);
        waitUntil(() -> replies().size() == 2);

        assertThat(replies().get(1)).isEqualTo(replies().get(0));
        JsonNode reply = jsonMapper.readTree(replies().getFirst());
        assertThat(reply.get("operation").asString()).isEqualTo("booking.cancel");
        assertThat(reply.get("ok").booleanValue()).isTrue();
        assertThat(reply.get("data")).isEqualTo(jsonMapper.readTree("""
            {"bookingRef": "%s", "bookingStatus": "CANCELLED", "cancelledBy": "CUSTOMER", "cancelledAt": "%s",
             "originalPaymentRef": "%s", "version": 3,
             "returnPayout": {"payoutRef": null, "status": "PENDING", "amount": {"amount": 20010, "currency": "USD"}, "failureReason": null}}
            """.formatted(bookingRef, reply.get("data").get("cancelledAt").asString(), booking.paymentReference())));
        assertThat(sends()).as("the reply tells CP, so there is no second outcome").hasSize(1);
        assertThat(messages(Topics.DEAD_LETTER)).isEmpty();

        waitUntil(() -> payouts().size() == 1);
        assertThat(payouts()).containsExactly("4 SUCCEEDED " + TRANSFERS.get(cpOrderId) + " null");
        confirmAll(providerId);
        assertThat(ASKED).as("sent back once").containsOnlyOnce(cpOrderId);
        assertThat(attention.list).isEmpty();
    }

    @Test
    void whenStripeRefusesTheBookingStaysCancelledAndCpAndAPersonAreTold() throws Exception {
        stripeStatus = 400;
        BookingModel booking = approve(PROVIDER_ON_SHARD_0);
        ShardedId bookingRef = ShardedId.of(PROVIDER_ON_SHARD_0, booking.bookingId());

        receptionInternalApi.cancel(PROVIDER_ON_SHARD_0, bookingRef, null);

        waitUntil(() -> payouts().size() == 2);
        assertThat(payouts()).containsExactlyInAnyOrder("4 PENDING null null", "5 FAILED null payout_failed: account_invalid");
        confirmAll(PROVIDER_ON_SHARD_0);
        assertThat(attention.list).singleElement().satisfies(line ->
            assertThat(line.getFormattedMessage()).startsWith("RETURN_FAILED").contains(cpOrderId, "account_invalid"));
        assertThat(receptionInternalApi.get(PROVIDER_ON_SHARD_0, bookingRef).summary().status()).isEqualTo(StayStatus.CANCELLED);
        assertThat(ASKED).as("not asked again by itself").containsOnlyOnce(cpOrderId);
    }

    @Test
    void whenStripesAnswerIsLostTheMoneyIsStillSentOnlyOnce() throws Exception {
        stripeStatus = 503;   // the transfer is made, but we do not hear it
        BookingModel booking = approve(PROVIDER_ON_SHARD_1);
        receptionInternalApi.cancel(PROVIDER_ON_SHARD_1, ShardedId.of(PROVIDER_ON_SHARD_1, booking.bookingId()), null);
        waitUntil(() -> ASKED.contains(cpOrderId));
        Thread.sleep(500);
        assertThat(payouts()).containsExactly("4 PENDING null null");
        String transfer = TRANSFERS.get(cpOrderId);

        stripeStatus = 200;
        // Instead of waiting 30 seconds
        shardClients.get((short) 1).sql("UPDATE return_payout SET next_try_at = now() WHERE booking_id = :id").param("id", booking.bookingId()).update();

        waitUntil(() -> payouts().size() == 2);
        assertThat(payouts()).contains("5 SUCCEEDED " + transfer + " null");
        assertThat(ASKED.stream().filter(cpOrderId::equals)).hasSize(2);
        confirmAll(PROVIDER_ON_SHARD_1);
    }

    // ---------- Helpers ----------
    private static String shardUrl(int shard) {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/shard_" + shard;
    }

    /** A guest's paid order for a new room, approved by the receptionist. */
    private BookingModel approve(UUID providerId) {
        short shard = ShardRouter.getDestinationShard(providerId);
        UUID roomId = UUID.randomUUID();
        shardClients.get(shard).sql("""
                INSERT INTO room (room_id, provider_id, branch_id, time_zone, nightly_rate, currency, base_quantity, source_updated_at)
                VALUES (:roomId, :providerId, gen_random_uuid(), 'Australia/Sydney', 10005, 'USD', 1, now())
                """).param("roomId", roomId).param("providerId", providerId).update();
        LocalDate checkIn = LocalDate.now().plusDays(20);
        QuoteModel quote = inventoryExternalApi.createQuote(shard, new StayRequest(providerId, roomId, checkIn, checkIn.plusDays(2), 1, 2, 0, false));
        BookingModel booking = bookingInternalApi.create(shard, new BookingOrder(providerId, quote.quoteId(), cpOrderId, "pi_" + cpOrderId,
            new Money(quote.totalAmount(), "USD"), "guest-1", "Lan Tran", OffsetDateTime.now()));
        receptionInternalApi.approve(providerId, ShardedId.of(providerId, booking.bookingId()));
        return booking;
    }

    private static HttpServer startStripe() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/v1/transfers", BookingOutcomeKafkaTest::answerAsStripe);
            server.start();
            return server;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void answerAsStripe(HttpExchange exchange) throws IOException {
        String form = URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        String order = form.replaceAll(".*transfer_group=([^&]+).*", "$1");
        ASKED.add(order);
        int status = stripeStatus;
        String body = "{\"error\": {\"type\": \"invalid_request_error\", \"code\": \"account_invalid\", \"message\": \"No such account\"}}";
        if (status != 400) {
            String key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
            String transfer = TRANSFERS.merge(order, "tr_" + key, (first, next) -> first.equals(next) ? first : first + " and " + next);
            body = "{\"id\": \"" + transfer + "\"}";
        }
        byte[] answer = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, answer.length);
        exchange.getResponseBody().write(answer);
        exchange.close();
    }

    /** What CP has been told about this order's money so far: version, status, transfer and reason. */
    private List<String> payouts() {
        return messages(Topics.PAYOUT_STATUS).stream().filter(message -> cpOrderId.equals(message.key()))
            .map(message -> jsonMapper.readTree(message.value()).get("data")).map(data -> {
                JsonNode payout = data.get("returnPayout");
                assertThat(payout.get("amount").get("amount").longValue()).isEqualTo(20_010);
                return data.get("version") + " " + payout.get("status").asString() + " " + payout.get("payoutRef").asString("null") + " "
                    + payout.get("failureReason").asString("null");
            }).distinct().toList();
    }

    /** CP confirms everything it was told about this order, so nothing of it is sent during another test. */
    private void confirmAll(UUID providerId) {
        JdbcClient shard = shardClients.get(ShardRouter.getDestinationShard(providerId));
        List<JsonNode> told = shard.sql("SELECT message FROM outcome_message WHERE cp_order_id = :id AND confirmed_at IS NULL").param("id", cpOrderId)
            .query(String.class).list().stream().map(jsonMapper::readTree).toList();
        for (JsonNode message : told) {
            answer(message.get("operation").asString(), message.get("correlationId").asString(),
                "\"ok\": true, \"data\": {\"recorded\": true, \"duplicate\": false}, \"error\": null");
        }
        waitUntil(() -> shard.sql("SELECT count(*) FROM outcome_message WHERE cp_order_id = :id AND confirmed_at IS NULL").param("id", cpOrderId)
            .query(Long.class).single() == 0);
    }

    /** What CP sends back. */
    private void answer(String outcomeId, String result) {
        answer("booking.outcome.record", outcomeId, result);
    }

    private void answer(String operation, String outcomeId, String result) {
        kafkaTemplate.send(Topics.PARTNER_ANSWERS, outcomeId, """
            {"schemaVersion": "1.0", "messageId": "%s", "correlationId": "%s", "operation": "%s",
             "source": "sea:cp", "target": "sea:pp", "sentAt": "%s", %s}
            """.formatted(UUID.randomUUID(), outcomeId, operation, Instant.now(), result)).join();
    }

    /** The customer's request, as CP sends it. */
    private void askToCancel(String messageId, String bookingRef) {
        kafkaTemplate.send(Topics.PARTNER_REQUESTS, cpOrderId, """
            {"schemaVersion": "1.0", "messageId": "%s-%s", "correlationId": "%s", "operation": "booking.cancel",
             "source": "sea:cp", "target": "sea:pp", "sentAt": "%s",
             "data": {"bookingRef": "%s", "cpOrderId": "%s", "customerId": "guest-1", "reason": null}}
            """.formatted(messageId, cpOrderId, cpOrderId, Instant.now(), bookingRef, cpOrderId)).join();
    }

    /** Our replies to this order's requests so far. */
    private List<String> replies() {
        return messages(Topics.PARTNER_REPLIES).stream().filter(message -> cpOrderId.equals(message.key())).map(ConsumerRecord::value).toList();
    }

    private boolean isConfirmed(UUID providerId, String outcomeId) {
        return shardClients.get(ShardRouter.getDestinationShard(providerId))
            .sql("SELECT confirmed_at IS NOT NULL AND next_send_at IS NULL FROM outcome_message WHERE outcome_id = :outcomeId")
            .param("outcomeId", outcomeId).query(Boolean.class).single();
    }

    private List<String> waitForSends(int count) {
        waitUntil(() -> sends().size() >= count);
        return sends();
    }

    /** What CP has received about this order so far. */
    private List<String> sends() {
        return messages(Topics.BOOKING_OUTCOMES).stream().filter(message -> cpOrderId.equals(message.key())).map(ConsumerRecord::value).toList();
    }

    private static List<ConsumerRecord<String, String>> messages(String topic) {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringDeserializer(), new StringDeserializer())) {
            TopicPartition partition = new TopicPartition(topic, 0);
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));
            long end = consumer.endOffsets(List.of(partition)).get(partition);
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            while (consumer.position(partition) < end) {
                consumer.poll(Duration.ofMillis(200)).forEach(found::add);
            }
            return found;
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
