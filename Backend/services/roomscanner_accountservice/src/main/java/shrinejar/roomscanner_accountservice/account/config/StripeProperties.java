package shrinejar.roomscanner_accountservice.account.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.stripe")
public record StripeProperties(
    String secretKey,
    String webhookSecret,
    String portalUrl) {}
