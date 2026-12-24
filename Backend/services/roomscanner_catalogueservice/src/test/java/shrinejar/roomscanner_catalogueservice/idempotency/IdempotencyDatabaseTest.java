package shrinejar.roomscanner_catalogueservice.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;

/**
 * What only a real PostgreSQL can show: parallel requests, the shared transaction and expiry. Also runs every
 * migration on an empty database. Skipped when Docker is not running, so start Docker before pushing.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = { "app.outbox.relay-enabled=false", "spring.kafka.listener.auto-startup=false" })
class IdempotencyDatabaseTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private IdempotencyExternalApi idempotencyExternalApi;

    @Autowired
    private IdempotencyCleanupJob cleanupJob;

    @Autowired
    private JdbcClient db;

    private final UUID provider = UUID.randomUUID();   // a new one per test, so tests do not see each other's rows

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
    }

    private String create(String key) {
        return idempotencyExternalApi.once(request(key), String.class, result -> true, this::insertBranch);
    }

    private CreateRequest request(String key) {
        return new CreateRequest(provider, key, "POST /branches", "same body");
    }

    private String insertBranch() {
        UUID branchId = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, 'VN-HCM', 'B', 'A')")
            .params(branchId, provider).update();
        return branchId.toString();
    }

    private int branches() {
        return db.sql("SELECT count(*) FROM branch WHERE provider_id = ?").param(provider).query(Integer.class).single();
    }

    private List<String> keys() {
        return db.sql("SELECT idempotency_key FROM idempotency_key WHERE provider_id = ?").param(provider).query(String.class).list();
    }

    private void expire(String key) {
        db.sql("UPDATE idempotency_key SET expires_at = now() - interval '1 second' WHERE provider_id = ? AND idempotency_key = ?")
            .params(provider, key).update();
    }

    @Test
    void parallelRequestsWithOneKeyCreateOnce() throws Exception {
        try (ExecutorService clicks = Executors.newFixedThreadPool(8)) {
            List<Callable<String>> sameRequest = IntStream.range(0, 8).<Callable<String>>mapToObj(i -> () -> create("key")).toList();
            List<String> results = clicks.invokeAll(sameRequest).stream().map(IdempotencyDatabaseTest::resultOf).distinct().toList();

            assertThat(results).hasSize(1);
        }
        assertThat(branches()).isEqualTo(1);
    }

    @Test
    void aCrashDuringTheCreateSavesNeitherTheRecordNorTheKey() {
        assertThatThrownBy(() -> idempotencyExternalApi.once(request("key"), String.class, result -> true, () -> {
            insertBranch();
            throw new IllegalStateException("crash");
        })).hasMessage("crash");
        assertThat(branches()).isZero();
        assertThat(keys()).isEmpty();

        create("key");   // the key is still free
        assertThat(branches()).isEqualTo(1);
    }

    @Test
    void anExpiredKeyCreatesAgain() {
        String first = create("key");
        assertThat(create("key")).isEqualTo(first);

        expire("key");

        assertThat(create("key")).isNotEqualTo(first);
        assertThat(branches()).isEqualTo(2);
    }

    @Test
    void theDailyJobDeletesOnlyExpiredKeys() {
        create("old");
        create("live");
        expire("old");

        cleanupJob.deleteExpiredKeys();

        assertThat(keys()).containsExactly("live");
    }

    private static <T> T resultOf(Future<T> future) {
        try {
            return future.get();
        } catch (Exception ex) {
            throw new AssertionError("A parallel request failed", ex);
        }
    }
}
