package shrinejar.roomscanner_accountservice.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.google.oauth")
public record GoogleProperties(
    String clientId,
    String clientSecret,
    String redirectUri) {}