package shrinejar.roomscanner_catalogueservice.shared.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/** Attention entries: ERROR lines on the ATTENTION logger, one per raise, with a fixed code and sorted details. */
class LoggerAttentionLogTest {

    private final Logger attentionLogger = (Logger) LoggerFactory.getLogger("ATTENTION");
    private final ListAppender<ILoggingEvent> written = new ListAppender<>();
    private final AttentionLog attentionLog = new LoggerAttentionLog();

    @BeforeEach
    void listen() {
        written.start();
        attentionLogger.addAppender(written);
    }

    @AfterEach
    void stopListening() {
        attentionLogger.detachAppender(written);
    }

    @Test
    void hasExactlyTheGuidesFourCodes() {
        assertThat(AttentionCode.values()).extracting(Enum::name).containsExactly(
            "ARCHIVE_STUCK", "EVENT_RETRY_EXHAUSTED", "DLQ_MESSAGE", "READ_MODEL_KEY_MISSING");
    }

    @ParameterizedTest
    @EnumSource(AttentionCode.class)
    void writesOneErrorLineOnTheAttentionLoggerPerRaise(AttentionCode code) {
        attentionLog.raise(code, Map.of("roomId", "r-1"));

        assertThat(written.list).singleElement().satisfies(line -> {
            assertThat(line.getLoggerName()).isEqualTo("ATTENTION");
            assertThat(line.getLevel()).isEqualTo(Level.ERROR);
            assertThat(line.getFormattedMessage()).isEqualTo(code + " {roomId=r-1}");
        });
    }

    @Test
    void listsTheDetailsByNameSoTheSameProblemAlwaysReadsTheSame() {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("roomId", "r-1");
        details.put("attempts", 3);
        details.put("requestId", "q-9");

        attentionLog.raise(AttentionCode.ARCHIVE_STUCK, details);

        assertThat(written.list.getFirst().getFormattedMessage())
            .isEqualTo("ARCHIVE_STUCK {attempts=3, requestId=q-9, roomId=r-1}");
    }

    @Test
    void writesTheEntryEvenWithoutDetails() {
        attentionLog.raise(AttentionCode.DLQ_MESSAGE, null);

        assertThat(written.list.getFirst().getFormattedMessage()).isEqualTo("DLQ_MESSAGE {}");
    }

    @Test
    void carriesTheCorrelationIdOfTheMessageBeingHandled() {
        try (Correlation.Scope scope = Correlation.open("msg_7f01")) {
            attentionLog.raise(AttentionCode.READ_MODEL_KEY_MISSING, Map.of("missingKeys", "price:v1:r-1"));
        }

        assertThat(written.list.getFirst().getMDCPropertyMap()).containsEntry(Correlation.MDC_KEY, "msg_7f01");
    }
}
