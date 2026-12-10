package shrinejar.roomscanner_catalogueservice.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.db")
record DatabaseProperties(
        String username,
        String password,
        String url,
        Pool pool) {

    /** Connection pool settings. */
    public record Pool(int maxSize, int minIdle, long connectionTimeoutMs) {
    }
}
