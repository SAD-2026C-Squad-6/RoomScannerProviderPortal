package shrinejar.roomscanner_accountservice.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The page is the frontend page that the link in the activation email opens. A user can ask for the email again
 * once per resend-wait, and at most max-resends times per resend-window.
 */
@ConfigurationProperties(prefix = "app.auth.activation")
public record ActivationProperties(
    String pageUrl,
    Duration linkLifetime,
    Duration resendWait,
    int maxResends,
    Duration resendWindow) {}
