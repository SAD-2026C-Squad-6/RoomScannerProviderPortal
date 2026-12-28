package shrinejar.roomscanner_catalogueservice.eventpicks;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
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
import org.testcontainers.postgresql.PostgreSQLContainer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import shrinejar.roomscanner_catalogueservice.eventpicks.dto.FavouritedEvent;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The inbox and its retries on a real PostgreSQL; time passes by moving the stored times. Skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=false",
    "app.events.answer-enabled=false"
})
class EventInboxDatabaseTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private EventInboxApi eventInboxApi;

    @Autowired
    private EventInboxCleanupJob eventInboxCleanupJob;

    @Autowired
    private JdbcClient db;

    private final Logger attentionLogger = (Logger) LoggerFactory.getLogger("ATTENTION");
    private final ListAppender<ILoggingEvent> attention = new ListAppender<>();

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
    }

    @BeforeEach
    void setUp() {
        db.sql("TRUNCATE event_inbox, outbox_event").update();
        attention.start();
        attentionLogger.addAppender(attention);
    }

    @AfterEach
    void stopListening() {
        attentionLogger.detachAppender(attention);
    }

    private static PartnerRequest favourited(String messageId, String data) {
        return new PartnerRequest(messageId, "c-" + messageId, JSON.readTree(data));
    }

    private static PartnerRequest favourited(String messageId) {
        return favourited(messageId, """
            {"eventId": "e-1", "cityId": "VN-HCM", "customerId": "k-1", "event": {"name": "Tet Fair", "location": "District 1"}}""");
    }

    private void timePasses(Duration time) {
        db.sql("UPDATE event_inbox SET next_attempt_at = next_attempt_at - ? * interval '1 second'").param(time.toSeconds()).update();
    }

    /** The messages for CP, oldest first. */
    private List<JsonNode> published() {
        return db.sql("SELECT CAST(payload AS text) FROM outbox_event WHERE topic = 'cp.events' AND NOT adds_event_id ORDER BY sequence_no")
            .query(String.class).list().stream().map(JSON::readTree).toList();
    }

    @Test
    void answersOnceAndSendsTheSameAnswerWhenCpAsksAgain() {
        eventInboxApi.receive(favourited("m-1"));
        eventInboxApi.receive(favourited("m-1"));   // a copy while the first is being worked on
        assertThat(published()).isEmpty();

        FavouritedEvent event = eventInboxApi.claimDue().orElseThrow();
        eventInboxApi.answer(event, List.of());
        eventInboxApi.answer(event, List.of());     // another instance was slower
        assertThat(published()).hasSize(1);
        assertThat(published().getFirst().get("ok").booleanValue()).isTrue();
        assertThat(published().getFirst().get("operation").stringValue()).isEqualTo("event.notification");
        assertThat(published().getFirst().get("correlationId").stringValue()).isEqualTo("c-m-1");
        assertThat(published().getFirst().get("data")).isEqualTo(JSON.readTree("""
            {"eventId": "e-1", "cityId": "VN-HCM", "event": {"name": "Tet Fair", "location": "District 1"}, "providers": [],
             "searchPath": "/search?cityId=VN-HCM"}"""));

        // Another order of the fields is still the same message
        eventInboxApi.receive(favourited("m-1", """
            {"event": {"location": "District 1", "name": "Tet Fair"}, "customerId": "k-1", "cityId": "VN-HCM", "eventId": "e-1"}"""));
        assertThat(published()).hasSize(2);
        assertThat(published().getLast()).isEqualTo(published().getFirst());
        assertThat(eventInboxApi.claimDue()).isEmpty();
    }

    @Test
    void theSameMessageIdWithOtherDataIsRefusedAndTheFirstStays() {
        eventInboxApi.receive(favourited("m-1"));
        eventInboxApi.receive(favourited("m-1", "{\"eventId\": \"e-2\", \"cityId\": \"VN-HCM\", \"event\": {}}"));

        assertThat(published()).singleElement().satisfies(refusal -> {
            assertThat(refusal.get("ok").booleanValue()).isFalse();
            assertThat(refusal.get("error").get("code").stringValue()).isEqualTo("INVALID_REQUEST");
            assertThat(refusal.get("error").get("details").get(0).get("field").stringValue()).isEqualTo("messageId");
        });
        assertThat(eventInboxApi.claimDue()).hasValueSatisfying(event -> assertThat(event.eventId()).isEqualTo("e-1"));
    }

    @Test
    void anEventThatCannotBeUsedIsRefusedAtOnceAndTheSameWayAgain() {
        eventInboxApi.receive(favourited("m-1", "{\"eventId\": \"e-1\", \"cityId\": \"FR-PAR\", \"event\": {}}"));
        eventInboxApi.receive(favourited("m-1", "{\"eventId\": \"e-1\", \"cityId\": \"FR-PAR\", \"event\": {}}"));
        eventInboxApi.receive(new PartnerRequest("m-2", "c-2", JSON.missingNode()));

        List<JsonNode> refusals = published();
        assertThat(refusals).hasSize(3).allSatisfy(refusal -> {
            assertThat(refusal.get("ok").booleanValue()).isFalse();
            assertThat(refusal.get("data").isNull()).isTrue();
            assertThat(refusal.get("error").get("code").stringValue()).isEqualTo("INVALID_REQUEST");
        });
        assertThat(refusals.get(0).get("error").get("details")).isEqualTo(
            JSON.readTree("[{\"field\": \"cityId\", \"issue\": \"Is not in the city list\"}]"));
        assertThat(refusals.get(1)).isEqualTo(refusals.get(0));
        assertThat(refusals.get(2).get("error").get("details")).hasSize(3);
        assertThat(eventInboxApi.claimDue()).isEmpty();
    }

    @Test
    void withoutRatingsItRetriesEvery5MinutesThenTellsAPersonOnceAndRetriesHourly() {
        eventInboxApi.receive(favourited("m-1"));

        for (int attempt = 1; attempt <= 4; attempt++) {   // the first try and 3 retries
            assertThat(attention.list).isEmpty();
            FavouritedEvent event = eventInboxApi.claimDue().orElseThrow();
            assertThat(event.attempts()).isEqualTo(attempt);
            eventInboxApi.attemptFailed(event);
            timePasses(Duration.ofMinutes(4));
            assertThat(eventInboxApi.claimDue()).isEmpty();
            timePasses(Duration.ofMinutes(1));
        }
        assertThat(attention.list).singleElement().satisfies(line -> assertThat(line.getFormattedMessage())
            .startsWith("EVENT_RETRY_EXHAUSTED").contains("e-1").contains("VN-HCM"));

        assertThat(eventInboxApi.claimDue()).isEmpty();     // 5 minutes are not enough any more
        timePasses(Duration.ofMinutes(55));
        FavouritedEvent late = eventInboxApi.claimDue().orElseThrow();
        eventInboxApi.attemptFailed(late);
        assertThat(attention.list).hasSize(1);

        timePasses(Duration.ofHours(1));
        eventInboxApi.answer(eventInboxApi.claimDue().orElseThrow(), List.of());
        assertThat(published()).hasSize(1);                 // late, but never lost
    }

    @Test
    void severalInstancesNeverWorkOnOneEventTogether() throws Exception {
        for (int i = 0; i < 20; i++) {
            eventInboxApi.receive(favourited("m-" + i));
        }
        List<String> claimed = new ArrayList<>();
        try (ExecutorService instances = Executors.newFixedThreadPool(4)) {
            Callable<List<String>> instance = () -> {
                List<String> mine = new ArrayList<>();
                for (int empty = 0; empty < 3;) {   // a claim can come back empty while the others hold the rows
                    var event = eventInboxApi.claimDue();
                    event.ifPresent(found -> mine.add(found.messageId()));
                    empty = event.isPresent() ? 0 : empty + 1;
                }
                return mine;
            };
            for (Future<List<String>> result : instances.invokeAll(List.of(instance, instance, instance, instance))) {
                claimed.addAll(result.get());
            }
        }
        assertThat(claimed).hasSize(20).doesNotHaveDuplicates();
    }

    @Test
    void forgetsAnswersAfter7DaysButNeverAnEventWithoutOne() {
        for (String messageId : List.of("old", "recent", "unanswered")) {
            eventInboxApi.receive(favourited(messageId));
        }
        for (int i = 0; i < 3; i++) {
            FavouritedEvent event = eventInboxApi.claimDue().orElseThrow();
            if (!event.messageId().equals("unanswered")) {
                eventInboxApi.answer(event, List.of());
            }
        }
        db.sql("UPDATE event_inbox SET received_at = now() - interval '8 days' WHERE message_id <> 'recent'").update();

        eventInboxCleanupJob.deleteOldAnswers();

        assertThat(db.sql("SELECT message_id FROM event_inbox").query(String.class).list())
            .containsExactlyInAnyOrder("recent", "unanswered");
    }
}
