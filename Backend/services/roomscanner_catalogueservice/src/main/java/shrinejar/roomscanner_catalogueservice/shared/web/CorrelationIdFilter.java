package shrinejar.roomscanner_catalogueservice.shared.web;

import java.io.IOException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;

/**
 * Gives every HTTP request a correlationId before anything else runs: the caller's X-Correlation-Id when it sends
 * a usable one (the gateway or another service), a new one otherwise. The reply carries it back, so a frontend
 * error can be matched to the service's log lines.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        try (Correlation.Scope scope = Correlation.open(request.getHeader(HEADER))) {
            response.setHeader(HEADER, scope.id());
            chain.doFilter(request, response);
        }
    }
}
