package shrinejar.roomscanner_catalogueservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy;
import ch.qos.logback.core.util.FileSize;

import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/**
 * The service's own log, as the running app writes it: a rolling file of 10 MB x 7, and every line of a request
 * marked with that request's correlationId. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = { "app.outbox.relay-enabled=false", "spring.kafka.listener.auto-startup=false" })
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class LoggingTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;


    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
    }

    /** The file appender the running app really uses, as Logback set it up from application.properties. */
    private static RollingFileAppender<ILoggingEvent> fileAppender() {
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        return (RollingFileAppender<ILoggingEvent>) root.getAppender("FILE");
    }

    @Test
    void writesOneRollingFileOf10MegabytesAndKeeps7() {
        RollingFileAppender<ILoggingEvent> file = fileAppender();
        SizeAndTimeBasedRollingPolicy<?> policy = (SizeAndTimeBasedRollingPolicy<?>) file.getRollingPolicy();

        assertThat(Path.of(file.getFile())).endsWith(Path.of("logs", "catalogue.log"));   // /var/log/catalogue/ in Docker
        // Logback keeps the size without a getter
        assertThat(((FileSize) ReflectionTestUtils.getField(policy, "maxFileSize")).getSize()).isEqualTo(10L * 1024 * 1024);
        assertThat(policy.getMaxHistory()).isEqualTo(7);
    }

    @Test
    void marksEveryLineOfARequestWithItsCorrelationIdInTheConsoleAndTheFile(CapturedOutput output) throws Exception {
        String correlationId = "log-test-" + UUID.randomUUID().toString().substring(0, 8);

        MockHttpServletResponse response = mockMvc.perform(post(ApiPaths.CATALOGUE + "/branches")
                .header(ProviderIdHeader.NAME, UUID.randomUUID())
                .header("X-Correlation-Id", correlationId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Saigon Central\", \"address\": \"1 Le Loi\", \"cityId\": \"VN-HCM\"}"))
            .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(response.getHeader("X-Correlation-Id")).isEqualTo(correlationId);
        // INFO for a state change, with the request's id in brackets
        assertThat(output.getOut()).containsPattern("INFO .*\\[" + correlationId + "\\] .*Branch .* created in VN-HCM");
        assertThat(Files.readString(Path.of(fileAppender().getFile()), StandardCharsets.UTF_8)).contains("[" + correlationId + "]");
    }
}
