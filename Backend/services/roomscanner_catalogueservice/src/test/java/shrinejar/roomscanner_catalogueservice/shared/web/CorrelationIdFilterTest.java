package shrinejar.roomscanner_catalogueservice.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;

/** Every request runs with a correlationId in the log context, and the reply tells the caller which one. */
class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/catalogue/branches");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicReference<String> seenByTheController = new AtomicReference<>();
    private final FilterChain chain = (req, res) -> seenByTheController.set(Correlation.current());

    @Test
    void usesTheCallersIdAndSendsItBack() throws Exception {
        request.addHeader("X-Correlation-Id", "gw-4f2a");

        filter.doFilter(request, response, chain);

        assertThat(seenByTheController).hasValue("gw-4f2a");
        assertThat(response.getHeader("X-Correlation-Id")).isEqualTo("gw-4f2a");
    }

    @Test
    void makesAnIdWhenTheCallerSendsNone() throws Exception {
        filter.doFilter(request, response, chain);

        assertThat(seenByTheController.get()).isNotBlank();
        assertThat(response.getHeader("X-Correlation-Id")).isEqualTo(seenByTheController.get());
    }

    @Test
    void replacesAnIdThatCouldBreakALogLine() throws Exception {
        request.addHeader("X-Correlation-Id", "fake\nERROR injected");

        filter.doFilter(request, response, chain);

        assertThat(seenByTheController.get()).doesNotContain("\n", "injected");
    }

    @Test
    void leavesNoIdBehindEvenWhenTheRequestFails() {
        FilterChain failing = (req, res) -> { throw new ServletException("boom"); };

        assertThatThrownBy(() -> filter.doFilter(request, response, failing)).isInstanceOf(ServletException.class);
        assertThat(Correlation.current()).isNull();
    }

    @Test
    void leavesNoIdBehindAfterARequest() throws Exception {
        filter.doFilter(request, response, chain);

        assertThat(Correlation.current()).isNull();
    }
}
