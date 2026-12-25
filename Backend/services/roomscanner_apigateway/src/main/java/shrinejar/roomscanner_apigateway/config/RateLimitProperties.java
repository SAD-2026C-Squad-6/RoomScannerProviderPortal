package shrinejar.roomscanner_apigateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** How many tokens a client's bucket holds, and how fast it refills. */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(int capacity, int refillPerMinute) {

    public RateLimitProperties {
        if (capacity < 1 || refillPerMinute < 1) {
            throw new IllegalStateException("app.rate-limit.capacity and refill-per-minute must be at least 1");
        }
    }
}
