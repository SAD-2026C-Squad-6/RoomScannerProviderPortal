package shrinejar.roomscanner_accountservice.auth.lib;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.auth.config.GoogleProperties;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@EnableConfigurationProperties(GoogleProperties.class)
public class GoogleClient {

    private static final Logger log = LoggerFactory.getLogger(GoogleClient.class);

    // Constants
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    // Internal beans
    private final GoogleProperties googleProperties;

    // Attributes
    private final RestClient restClient;

    @Autowired
    GoogleClient(GoogleProperties googleProperties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(TIMEOUT);
        factory.setReadTimeout(TIMEOUT);

        this.googleProperties = googleProperties;
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    // Constructor for automated testing
    GoogleClient(GoogleProperties google, RestClient.Builder builder) {
        this.googleProperties = google;
        this.restClient = builder.build();
    }

    // Redeem the SSO Token to get user's identity
    public Optional<GoogleIdentity> redeemSSOToken(String token) {
        // Redeem the token
        JsonNode response;
        try {
            response = exchangeToken(token);
        } catch (HttpClientErrorException e) {
            // The token is wrong, expired or already used
            if (e.getResponseBodyAsString().contains("invalid_grant")) {
                log.warn("Google refused a sign-in token: {}", e.getMessage());
                return Optional.empty();
            }
            // Any other refusal means our own Google settings are wrong
            throw e;
        } catch (RestClientException e) {
            // Google is down or too slow. A read timeout arrives here too
            log.warn("Google sign-in is unavailable: {}", e.toString());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in is temporarily unavailable. Please try again later");
        }

        // Process the response
        String[] parts = response.path("id_token").asString("").split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));

        // Read subject and email of user
        String subject = claims.path("sub").asString("");
        String email = claims.path("email").asString("");
        if (subject.isBlank() || email.isBlank()) {
            return Optional.empty();
        }

        // Check token issuer
        if (!ISSUERS.contains(claims.path("iss").asString(""))) {
            return Optional.empty();
        }

        // Check token targeted audience
        if (!googleProperties.clientId().equals(claims.path("aud").asString(""))) {
            return Optional.empty();
        }

        // Check token expiry
        if (claims.path("exp").asLong(0) <= Instant.now().getEpochSecond()) {
            return Optional.empty();
        }

        // Check if the associated email is verified
        if (!claims.path("email_verified").asBoolean(false)) {
            return Optional.empty();
        }

        return Optional.of(new GoogleIdentity(subject, FieldFormatToolset.lower(email)));
    }

    // Helper to call Google token API
    private JsonNode exchangeToken(String token) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "authorization_code");
        form.put("code", token);
        form.put("client_id", googleProperties.clientId());
        form.put("client_secret", googleProperties.clientSecret());
        form.put("redirect_uri", googleProperties.redirectUri());

        return restClient.post()
            .uri(TOKEN_URL)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(JsonNode.class);
    }
}
