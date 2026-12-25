package shrinejar.roomscanner_apigateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Both keys are Base64. Neither can create a token: that needs the Account Service's private key. */
@ConfigurationProperties(prefix = "app.auth.token")
public record TokenProperties(String encryptionKey, String verifyKey) {}
