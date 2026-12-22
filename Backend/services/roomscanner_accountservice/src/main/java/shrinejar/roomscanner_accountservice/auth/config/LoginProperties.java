package shrinejar.roomscanner_accountservice.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** When wrong passwords lock an account, and for how long. */
@ConfigurationProperties(prefix = "app.auth.login")
public record LoginProperties(
    int maxAttempts,
    Duration attemptLifetime,
    Duration lockLifetime) {}
