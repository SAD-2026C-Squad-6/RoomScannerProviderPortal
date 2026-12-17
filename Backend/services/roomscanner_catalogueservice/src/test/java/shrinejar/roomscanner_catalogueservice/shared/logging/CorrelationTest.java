package shrinejar.roomscanner_catalogueservice.shared.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/** The correlationId is in the log context exactly while a request or message is handled. */
class CorrelationTest {

    // 65 characters, one more than an id may have
    private static final String TOO_LONG = "12345678901234567890123456789012345678901234567890123456789012345";

    @AfterEach
    void clean() {
        MDC.clear();
    }

    @Test
    void keepsAUsableIdUntilTheScopeCloses() {
        try (Correlation.Scope scope = Correlation.open("req_search_1c90")) {
            assertThat(scope.id()).isEqualTo("req_search_1c90");
            assertThat(Correlation.current()).isEqualTo("req_search_1c90");
        }
        assertThat(Correlation.current()).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "has space", "line\nbreak", "{json}", TOO_LONG })
    void replacesAMissingOrUnsafeIdWithANewOne(String sent) {
        try (Correlation.Scope scope = Correlation.open(sent)) {
            assertThat(scope.id()).isNotEqualTo(sent).matches("[0-9a-f-]{36}");
            assertThat(Correlation.current()).isEqualTo(scope.id());
        }
    }

    @Test
    void restoresTheOuterIdWhenAnInnerScopeCloses() {
        try (Correlation.Scope request = Correlation.open("request-1")) {
            try (Correlation.Scope event = Correlation.open("event-2")) {
                assertThat(Correlation.current()).isEqualTo("event-2");
            }
            assertThat(Correlation.current()).isEqualTo("request-1");
        }
        assertThat(Correlation.current()).isNull();
    }
}
