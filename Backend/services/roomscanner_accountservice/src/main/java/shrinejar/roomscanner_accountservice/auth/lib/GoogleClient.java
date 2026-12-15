package shrinejar.roomscanner_accountservice.auth.lib;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import shrinejar.roomscanner_accountservice.auth.config.GoogleProperties;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@EnableConfigurationProperties(GoogleProperties.class)
public class GoogleClient {

    private static final Logger log = LoggerFactory.getLogger(GoogleClient.class);

    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final GoogleProperties googleProperties;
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

    public Optional<GoogleIdentity> redeemSSOToken(String token) {
        // Redeem the token
        JsonNode response;
        try {
            response = exchangeToken(token);
        } catch (HttpClientErrorException.BadRequest e) {
            log.warn("Google rejected the token: {}", e.getResponseBodyAsString());
            return Optional.empty();
        }

        String[] parts = response.path("id_token").asString("").split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }

        // Read the user identity from the ID token
        JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));

        String subject = claims.path("sub").asString("");
        String email = claims.path("email").asString("");
        boolean trusted = ISSUERS.contains(claims.path("iss").asString(""))
            && googleProperties.clientId().equals(claims.path("aud").asString(""))
            && claims.path("exp").asLong(0) > Instant.now().getEpochSecond()
            && claims.path("email_verified").asBoolean(false);

        if (!trusted || subject.isBlank() || email.isBlank()) {
            return Optional.empty();
        }

        return Optional.of(new GoogleIdentity(subject, FieldFormatToolset.lower(email)));
    }

    private JsonNode exchangeToken(String token) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", token);   // Google's name for it
        form.add("client_id", googleProperties.clientId());
        form.add("client_secret", googleProperties.clientSecret());
        form.add("redirect_uri", googleProperties.redirectUri());

        return restClient.post()
            .uri(TOKEN_URL)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(JsonNode.class);
    }
}
