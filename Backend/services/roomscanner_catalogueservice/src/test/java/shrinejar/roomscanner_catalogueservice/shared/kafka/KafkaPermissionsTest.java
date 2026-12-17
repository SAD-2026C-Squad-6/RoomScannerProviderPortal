package shrinejar.roomscanner_catalogueservice.shared.kafka;

import static org.apache.kafka.common.acl.AclOperation.READ;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.ScramCredentialInfo;
import org.apache.kafka.clients.admin.ScramMechanism;
import org.apache.kafka.clients.admin.UserScramCredentialUpsertion;
import org.apache.kafka.common.acl.AccessControlEntry;
import org.apache.kafka.common.acl.AclBinding;
import org.apache.kafka.common.acl.AclPermissionType;
import org.apache.kafka.common.resource.PatternType;
import org.apache.kafka.common.resource.ResourcePattern;
import org.apache.kafka.common.resource.ResourceType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.shared.event.Topics;

/**
 * The service on a Kafka that checks logins and permissions like the team's, which the other tests do not. It starts
 * before its login exists, as on the first start of the whole setup, and every listener must still get to work once
 * the login and the permissions of kafka-setup are there. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
    "app.outbox.relay-enabled=false",
    "spring.kafka.listener.auto-startup=true",
    "KAFKA_PROVIDER_PORTAL_USERNAME=" + KafkaPermissionsTest.USER,
    "KAFKA_PROVIDER_PORTAL_PASSWORD=" + KafkaPermissionsTest.PASSWORD
})
class KafkaPermissionsTest {

    static final String USER = "pp-test";
    static final String PASSWORD = "pp-test-password";
    private static final Duration WAIT = Duration.ofSeconds(60);
    private static final String PLAIN = "org.apache.kafka.common.security.plain.PlainLoginModule required "
        + "username=\"admin\" password=\"admin\"";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    // Clients sign in: the admin with PLAIN, the service with SCRAM-SHA-512. Only Kafka itself stays anonymous.
    @Container
    private static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer("confluentinc/cp-kafka:8.3.3")
        .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false")
        .withEnv("KAFKA_LISTENER_SECURITY_PROTOCOL_MAP", "BROKER:PLAINTEXT,PLAINTEXT:SASL_PLAINTEXT,CONTROLLER:PLAINTEXT")
        .withEnv("KAFKA_LISTENER_NAME_PLAINTEXT_SASL_ENABLED_MECHANISMS", "PLAIN,SCRAM-SHA-512")
        .withEnv("KAFKA_LISTENER_NAME_PLAINTEXT_PLAIN_SASL_JAAS_CONFIG", PLAIN + " user_admin=\"admin\";")
        .withEnv("KAFKA_LISTENER_NAME_PLAINTEXT_SCRAM___SHA___512_SASL_JAAS_CONFIG",
            "org.apache.kafka.common.security.scram.ScramLoginModule required;")
        .withEnv("KAFKA_AUTHORIZER_CLASS_NAME", "org.apache.kafka.metadata.authorizer.StandardAuthorizer")
        .withEnv("KAFKA_SUPER_USERS", "User:ANONYMOUS;User:admin")
        .withEnv("KAFKA_ALLOW_EVERYONE_IF_NO_ACL_FOUND", "false");

    @Autowired
    private KafkaListenerEndpointRegistry listeners;

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Test
    void everyListenerWorksOnceKafkaSetupHasRun() throws Exception {
        assertThat(listeners.getListenerContainers()).isNotEmpty();
        Thread.sleep(3000);   // long enough for every listener to have been refused at least once
        assertThat(notListening()).hasSameSizeAs(listeners.getListenerContainers());

        runKafkaSetup();

        Instant end = Instant.now().plus(WAIT);
        while (!notListening().isEmpty() && Instant.now().isBefore(end)) {
            Thread.sleep(200);
        }
        assertThat(notListening()).as("listeners without a topic after " + WAIT).isEmpty();
    }

    private List<String> notListening() {
        return listeners.getListenerContainers().stream()
            .filter(listener -> listener.getAssignedPartitions() == null || listener.getAssignedPartitions().isEmpty())
            .map(MessageListenerContainer::getListenerId).toList();
    }

    /** What kafka-setup gives the Provider Portal's account: its own topics and groups, and CP's two topics. */
    private static void runKafkaSetup() throws Exception {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers(),
            "security.protocol", "SASL_PLAINTEXT", "sasl.mechanism", "PLAIN", "sasl.jaas.config", PLAIN + ";"))) {
            admin.createTopics(List.of("pp.requests", "pp.responses", "cp.requests", "cp.responses",
                Topics.PROFILE_CHANGED, Topics.ROOM_SELLABLE, Topics.ROOM_CLOSED, Topics.DEAD_LETTER).stream().map(name -> new NewTopic(name, 1, (short) 1)).toList()).all().get();
            admin.alterUserScramCredentials(List.of(new UserScramCredentialUpsertion(USER,
                new ScramCredentialInfo(ScramMechanism.SCRAM_SHA_512, 8192), PASSWORD))).all().get();
            admin.createAcls(List.of(
                mayRead(ResourceType.TOPIC, "provider.", PatternType.PREFIXED),
                mayRead(ResourceType.GROUP, USER + ".", PatternType.PREFIXED),
                mayRead(ResourceType.TOPIC, "pp.requests", PatternType.LITERAL),
                mayRead(ResourceType.TOPIC, "cp.responses", PatternType.LITERAL))).all().get();
        }
    }

    private static AclBinding mayRead(ResourceType type, String name, PatternType pattern) {
        return new AclBinding(new ResourcePattern(type, name, pattern),
            new AccessControlEntry("User:" + USER, "*", READ, AclPermissionType.ALLOW));
    }
}
