package shrinejar.roomscanner_accountservice.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** The page is the frontend page that the link in the activation email opens. */
@ConfigurationProperties(prefix = "app.auth.activation")
public record ActivationProperties(
    String pageUrl,
    Duration linkLifetime) {}
