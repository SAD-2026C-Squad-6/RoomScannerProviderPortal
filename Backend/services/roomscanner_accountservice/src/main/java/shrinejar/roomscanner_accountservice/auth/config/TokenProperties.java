package shrinejar.roomscanner_accountservice.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Both keys are Base64. The signing key stays in this service; the API Gateway also holds the encryption key. */
@ConfigurationProperties(prefix = "app.auth.token")
public record TokenProperties(
    String signingKey,
    String encryptionKey,
    Duration accessLifetime) {}
