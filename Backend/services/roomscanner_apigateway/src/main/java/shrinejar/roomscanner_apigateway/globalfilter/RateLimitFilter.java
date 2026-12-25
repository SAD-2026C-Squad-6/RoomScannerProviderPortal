package shrinejar.roomscanner_apigateway.globalfilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import shrinejar.roomscanner_apigateway.config.RateLimitProperties;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)   // right after CORS, so a 429 still has the CORS headers
@EnableConfigurationProperties(RateLimitProperties.class)
class RateLimitFilter extends OncePerRequestFilter {

    private static final int BUCKETS_BEFORE_CLEANUP = 10_000;

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final double capacity;
    private final double tokensPerSecond;

    RateLimitFilter(RateLimitProperties limit) {
        this.capacity = limit.capacity();
        this.tokensPerSecond = limit.refillPerMinute() / 60.0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        removeFullBuckets();
        Bucket bucket = buckets.computeIfAbsent(request.getRemoteAddr(), clientIp -> new Bucket());

        long waitSeconds = bucket.takeToken();
        if (waitSeconds > 0) {
            rejectRequest(response, waitSeconds);
            return;                              // the chain stops here
        }
        chain.doFilter(request, response);
    }

    private void removeFullBuckets() {
        if (buckets.size() > BUCKETS_BEFORE_CLEANUP) {
            buckets.values().removeIf(Bucket::isFull);
        }
    }

    private void rejectRequest(HttpServletResponse response, long retryAfterSeconds) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("""
                {"title":"Too Many Requests","status":429,"detail":"Too many requests. Try again in %d s."}"""
                .formatted(retryAfterSeconds));
    }

    private class Bucket {

        private double tokens = capacity;
        private long refilledAt = System.nanoTime();

        synchronized long takeToken() {
            refill();
            if (tokens >= 1) {
                tokens = tokens - 1;
                return 0;
            }
            return (long) Math.ceil((1 - tokens) / tokensPerSecond);
        }

        synchronized boolean isFull() {
            refill();
            return tokens >= capacity;
        }
        
        private void refill() {
            long now = System.nanoTime();
            double secondsPassed = (now - refilledAt) / 1_000_000_000.0;
            tokens = Math.min(capacity, tokens + secondsPassed * tokensPerSecond);
            refilledAt = now;
        }
    }
}
