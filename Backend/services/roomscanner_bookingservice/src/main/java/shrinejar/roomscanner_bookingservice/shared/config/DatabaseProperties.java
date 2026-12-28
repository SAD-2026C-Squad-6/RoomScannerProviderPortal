package shrinejar.roomscanner_bookingservice.shared.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.db")
record DatabaseProperties(
        String username,
        String password,
        List<String> shardUrls,
        Pool pool) {

    /** Connection pool settings shared by every pool. */
    public record Pool(int maxSize, int minIdle, long connectionTimeoutMs) {
    }
}
