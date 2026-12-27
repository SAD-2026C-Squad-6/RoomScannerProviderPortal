package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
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
 * C7 and B3 end to end, plus B5: Booking and payment's room.closed on a real Kafka finishes an archive, and the
 * re-request job asks again on a real PostgreSQL. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=false",
    "app.archive.resend-enabled=false",   // each test runs the job itself
    "spring.kafka.properties.security.protocol=PLAINTEXT",
    "spring.kafka.listener.auto-startup=true",
    "app.kafka.retry.interval-ms=100"
})
class RoomArchiveKafkaTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    @Autowired
    private ArchiveResendApi archiveResendApi;

    @Autowired
    private SearchExternalApi searchExternalApi;

    @Autowired
    private JdbcClient db;

    private final UUID providerId = UUID.randomUUID();
    private final Logger attentionLogger = (Logger) LoggerFactory.getLogger("ATTENTION");
    private final ListAppender<ILoggingEvent> attention = new ListAppender<>();

    record Pending(int attempts, boolean stuck) {}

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
            admin.createTopics(List.of(new NewTopic(Topics.ROOM_CLOSED, 3, (short) 1),
                new NewTopic(Topics.DEAD_LETTER, 3, (short) 1))).all().get();
        }
    }

    @BeforeEach
    void setUp() {
        attention.start();
        attentionLogger.addAppender(attention);
        db.sql("INSERT INTO provider_summary (provider_id, company_name, provider_type, source_updated_at) VALUES (?, 'Rex', 'HOTEL', now())")
            .param(providerId).update();
        // Rooms of other tests stay pending; push them out of the job's reach so each test sees only its own
        db.sql("UPDATE room_listing SET archive_last_sent_at = now() + interval '1 day', archive_stuck_at = NULL WHERE status = 'ARCHIVE_PENDING'")
            .update();
    }

    @AfterEach
    void stopListening() {
        attentionLogger.detachAppender(attention);
    }

    /** An ACTIVE room with an amenity and an image, then asked to archive: requested and last asked so long ago. */
    private UUID pendingRoom(UUID requestId, int attempts, int minutesSinceLastAsked, boolean stuck) {
        UUID branchId = UUID.randomUUID();
        UUID roomId = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, 'VN-HCM', 'B', 'A')")
            .params(branchId, providerId).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)").params(roomId, branchId, providerId).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, 'Deluxe', 'DOUBLE', 2, 'ACTIVE')")
            .param(roomId).update();
        db.sql("INSERT INTO room_amenity (room_id, amenity_code) VALUES (?, 'FREE_WIFI')").param(roomId).update();
        db.sql("INSERT INTO room_image (image_id, room_id, storage_key, content_type, position) VALUES (?, ?, ?, 'image/png', 1)")
            .params(UUID.randomUUID(), roomId, roomId + "/image").update();
        db.sql("""
            UPDATE room_listing SET status = 'ARCHIVE_PENDING', archive_request_id = ?, archive_attempts = ?,
                archive_requested_at = now() - interval '1 day', archive_last_sent_at = now() - ? * interval '1 minute',
                archive_stuck_at = CASE WHEN ? THEN now() - interval '1 hour' END
            WHERE room_id = ?
            """).params(requestId, attempts, minutesSinceLastAsked, stuck, roomId).update();
        return roomId;
    }

    private Pending pending(UUID roomId) {
        return db.sql("SELECT archive_attempts AS attempts, archive_stuck_at IS NOT NULL AS stuck FROM room_listing WHERE room_id = ?")
            .param(roomId).query(Pending.class).single();
    }

    /** The archive requests the outbox holds for the room, as their requestIds. */
    private List<String> requestsSent(UUID roomId) {
        return db.sql("SELECT payload->>'requestId' FROM outbox_event WHERE event_key = ? AND payload->>'type' = 'room.archive-requested'")
            .param(roomId.toString()).query(String.class).list();
    }

    private long stuckAlerts(UUID roomId) {
        return attention.list.stream().map(ILoggingEvent::getFormattedMessage)
            .filter(line -> line.startsWith("ARCHIVE_STUCK") && line.contains(roomId.toString())).count();
    }

    private static void send(UUID roomId, String json) throws Exception {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
            "bootstrap.servers", KAFKA.getBootstrapServers(),
            "key.serializer", StringSerializer.class.getName(),
            "value.serializer", StringSerializer.class.getName()))) {
            producer.send(new ProducerRecord<>(Topics.ROOM_CLOSED, roomId.toString(), json)).get();
        }
    }

    private static String closed(UUID roomId, UUID requestId) {
        return "{\"roomId\": \"%s\", \"requestId\": \"%s\", \"closedAt\": \"2026-12-17T09:30:00Z\"}"
            .formatted(roomId, requestId);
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

    private boolean archived(UUID roomId) {
        return db.sql("SELECT count(*) FROM archived_room_listing WHERE room_id = ?").param(roomId).query(Long.class).single() == 1;
    }

    // ---------- B3: room.closed ----------

    @Test
    void roomClosedForTheOpenRequestArchivesTheRoomAndKeepsItsIdentityAmenitiesAndImages() throws Exception {
        UUID requestId = UUID.randomUUID();
        UUID roomId = pendingRoom(requestId, 0, 0, false);

        // A stale reply first: the room must still be pending after it
        send(roomId, closed(roomId, UUID.randomUUID()));
        send(roomId, closed(roomId, requestId));
        send(roomId, closed(roomId, requestId));   // a repeat changes nothing

        eventually(() -> Optional.of(roomId).filter(this::archived));
        assertThat(db.sql("SELECT count(*) FROM room_listing WHERE room_id = ?").param(roomId).query(Long.class).single()).isZero();
        assertThat(db.sql("SELECT count(*) FROM room_identity WHERE room_id = ?").param(roomId).query(Long.class).single()).isOne();
        assertThat(db.sql("SELECT count(*) FROM room_amenity WHERE room_id = ?").param(roomId).query(Long.class).single()).isOne();
        assertThat(db.sql("SELECT count(*) FROM room_image WHERE room_id = ?").param(roomId).query(Long.class).single()).isOne();
        assertThat(db.sql("SELECT archived_at FROM archived_room_listing WHERE room_id = ?").param(roomId)
            .query(java.time.OffsetDateTime.class).single().toInstant()).isEqualTo(Instant.parse("2026-12-17T09:30:00Z"));
        assertThat(searchExternalApi.search(new SearchQuery(null, providerId, null, Set.of(), Set.of(), Set.of())))
            .extracting(RoomMatch::roomId).doesNotContain(roomId);
    }

    @Test
    void aStaleRoomClosedLeavesThePendingRoomAlone() throws Exception {
        UUID requestId = UUID.randomUUID();
        UUID roomId = pendingRoom(requestId, 0, 0, false);
        UUID markerRequest = UUID.randomUUID();
        UUID marker = pendingRoom(markerRequest, 0, 0, false);

        send(roomId, closed(roomId, UUID.randomUUID()));
        // Sent with the same key, so it is handled after the stale reply: once the marker is archived, that one is done
        send(roomId, closed(marker, markerRequest));
        eventually(() -> Optional.of(marker).filter(this::archived));

        assertThat(archived(roomId)).isFalse();
        assertThat(db.sql("SELECT status FROM room_listing WHERE room_id = ?").param(roomId).query(String.class).single())
            .isEqualTo("ARCHIVE_PENDING");
    }

    // ---------- B5: re-requests ----------

    @Test
    void asksAgainWithTheSameRequestIdOnlyOnceFiveMinutesHavePassed() {
        UUID requestId = UUID.randomUUID();
        UUID justAsked = pendingRoom(UUID.randomUUID(), 0, 1, false);
        UUID due = pendingRoom(requestId, 1, 6, false);

        archiveResendApi.resendDueArchiveRequests();

        assertThat(requestsSent(due)).containsExactly(requestId.toString());
        assertThat(pending(due)).isEqualTo(new Pending(2, false));
        assertThat(requestsSent(justAsked)).isEmpty();
        assertThat(pending(justAsked)).isEqualTo(new Pending(0, false));

        archiveResendApi.resendDueArchiveRequests();   // just asked again, so not due yet
        assertThat(requestsSent(due)).hasSize(1);
    }

    @Test
    void raisesArchiveStuckOnceAfterThreeReRequestsThenAsksHourly() {
        UUID requestId = UUID.randomUUID();
        UUID roomId = pendingRoom(requestId, 3, 6, false);

        archiveResendApi.resendDueArchiveRequests();
        archiveResendApi.resendDueArchiveRequests();

        assertThat(stuckAlerts(roomId)).isOne();
        assertThat(pending(roomId)).isEqualTo(new Pending(3, true));
        assertThat(requestsSent(roomId)).isEmpty();   // stuck: next request an hour after the last one

        db.sql("UPDATE room_listing SET archive_last_sent_at = now() - interval '61 minutes' WHERE room_id = ?").param(roomId).update();
        archiveResendApi.resendDueArchiveRequests();

        assertThat(requestsSent(roomId)).containsExactly(requestId.toString());
        assertThat(pending(roomId)).isEqualTo(new Pending(4, true));
        assertThat(stuckAlerts(roomId)).isOne();   // told once, not every hour
    }
}
