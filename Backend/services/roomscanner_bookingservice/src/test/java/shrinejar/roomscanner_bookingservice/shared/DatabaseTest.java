package shrinejar.roomscanner_bookingservice.shared;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The whole service on two shards in a real PostgreSQL, without Kafka, Redis and Stripe: for SQL, locks and endpoints. All its
 * subclasses share one start of the service. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@AutoConfigureMockMvc
@SpringBootTest(properties = {
    "eureka.client.enabled=false",
    "spring.data.redis.password=not-used",
    "spring.kafka.listener.auto-startup=false",
    "app.outbox.relay-enabled=false",
    "app.payout.sender-enabled=false",
    "app.read-model.writer-enabled=false"
})
public abstract class DatabaseTest {

    protected static final UUID PROVIDER_ON_SHARD_0 = UUID.fromString("9daf4ec4-f022-5c60-857c-7075316d9512");
    protected static final UUID PROVIDER_ON_SHARD_1 = UUID.fromString("7e9b81f4-2b89-4888-acc1-923a5d5261b2");

    // Started once for all subclasses, and removed by Testcontainers when the tests end
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    protected MockMvc mvc;

    @Autowired
    @Qualifier("bookingDBClients")
    private Map<Short, JdbcClient> shardClients;

    @Autowired
    @Qualifier("bookingDBTransactionManagers")
    private Map<Short, PlatformTransactionManager> shardTransactionManagers;

    @DynamicPropertySource
    static void shards(DynamicPropertyRegistry registry) throws SQLException {
        if (!POSTGRES.isRunning()) {
            POSTGRES.start();
            try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
                connection.createStatement().execute("CREATE DATABASE shard_0");
                connection.createStatement().execute("CREATE DATABASE shard_1");
            }
        }
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("app.db.shard-urls[0]", () -> shardUrl(0));
        registry.add("app.db.shard-urls[1]", () -> shardUrl(1));
    }

    private static String shardUrl(int shard) {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/shard_" + shard;
    }

    protected JdbcClient db(int shard) {
        return shardClients.get((short) shard);
    }

    protected TransactionTemplate transaction(int shard) {
        return new TransactionTemplate(shardTransactionManagers.get((short) shard));
    }

    /** A room on sale at 100.05 USD a night, in Sydney. */
    protected UUID saveRoom(int shard, UUID providerId, int quantity, UUID packageId) {
        UUID roomId = UUID.randomUUID();
        db(shard).sql("""
                INSERT INTO room (room_id, provider_id, branch_id, time_zone, nightly_rate, currency, base_quantity,
                                  package_id, source_updated_at)
                VALUES (:roomId, :providerId, gen_random_uuid(), 'Australia/Sydney', 10005, 'USD', :quantity,
                        CAST(:packageId AS uuid), now())
                """)
            .param("roomId", roomId)
            .param("providerId", providerId)
            .param("quantity", quantity)
            .param("packageId", packageId == null ? null : packageId.toString())
            .update();
        return roomId;
    }
}
