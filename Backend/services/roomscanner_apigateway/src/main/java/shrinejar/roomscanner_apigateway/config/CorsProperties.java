package shrinejar.roomscanner_apigateway.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Which web pages may call the gateway from a browser. */
@ConfigurationProperties(prefix = "app.cors")
public record CorsProperties(List<String> allowedOrigins) {}
