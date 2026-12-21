package shrinejar.roomscanner_accountservice.auth.lib;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.auth.config.GoogleProperties;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import tools.jackson.databind.json.JsonMapper;

/** The real client against a fake Google. */
class GoogleClientTest {

    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer google = MockRestServiceServer.bindTo(builder).build();
    private final GoogleClient client = new GoogleClient(
        new GoogleProperties("my-client-id", "my-secret", "http://localhost/auth/google/callback"), builder);

    @Test
    void sendsTheCodeWithOurCredentialsAndReturnsTheIdentity() {
        MultiValueMap<String, String> expected = new LinkedMultiValueMap<>();
        expected.add("grant_type", "authorization_code");
        expected.add("code", "the-code");
        expected.add("client_id", "my-client-id");
        expected.add("client_secret", "my-secret");
        expected.add("redirect_uri", "http://localhost/auth/google/callback");
        google.expect(requestTo(TOKEN_URL))
            .andExpect(method(HttpMethod.POST))
            .andExpect(content().formData(expected))
            .andRespond(withSuccess(tokenResponse(trustedClaims()), MediaType.APPLICATION_JSON));

        // The email is lowercased; the subject is kept exactly as sent
        assertThat(client.redeemSSOToken("the-code")).contains(new GoogleIdentity("Sub-123", "john.doe@gmail.com"));
        google.verify();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("untrustedClaims")
    void claimsThatCannotBeTrustedGiveNothing(String name, Consumer<Map<String, Object>> spoil) {
        Map<String, Object> claims = trustedClaims();
        spoil.accept(claims);
        google.expect(requestTo(TOKEN_URL)).andRespond(withSuccess(tokenResponse(claims), MediaType.APPLICATION_JSON));

        assertThat(client.redeemSSOToken("the-code")).isEmpty();
    }

    static Stream<Arguments> untrustedClaims() {
        return Stream.of(
            spoiled("another issuer", c -> c.put("iss", "https://evil.example.com")),
            spoiled("made for another app", c -> c.put("aud", "someone-elses-client-id")),
            spoiled("expired", c -> c.put("exp", Instant.now().getEpochSecond() - 10)),
            spoiled("email not verified", c -> c.put("email_verified", false)),
            spoiled("no subject", c -> c.remove("sub")),
            spoiled("no email", c -> c.remove("email")));
    }

    @Test
    void responseWithoutAnIdTokenGivesNothing() {
        google.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(client.redeemSSOToken("the-code")).isEmpty();
    }

    @Test
    void rejectedTokenGivesNothing() {
        google.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"invalid_grant\"}"));

        assertThat(client.redeemSSOToken("used-code")).isEmpty();
    }

    @Test
    void wrongClientSecretIsOurFaultSoItIsThrown() {
        google.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.redeemSSOToken("the-code"))
            .isInstanceOf(HttpClientErrorException.Unauthorized.class);
    }

    // Our redirect address or client id is wrong: trying again cannot help the user
    @ParameterizedTest
    @ValueSource(strings = { "redirect_uri_mismatch", "invalid_request" })
    void wrongGoogleSettingsAreOurFaultSoTheyAreThrown(String error) {
        google.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"" + error + "\"}"));

        assertThatThrownBy(() -> client.redeemSSOToken("the-code"))
            .isInstanceOf(HttpClientErrorException.BadRequest.class);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("outages")
    void aGoogleOutageIsServiceUnavailable(String name, ResponseCreator outage) {
        google.expect(requestTo(TOKEN_URL)).andRespond(outage);

        assertThatThrownBy(() -> client.redeemSSOToken("the-code"))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    static Stream<Arguments> outages() {
        return Stream.of(
            Arguments.of("Google answers 500", withStatus(HttpStatus.INTERNAL_SERVER_ERROR)),
            Arguments.of("Google answers 503", withStatus(HttpStatus.SERVICE_UNAVAILABLE)),
            Arguments.of("no connection or no answer in time", withException(new SocketTimeoutException("Read timed out"))));
    }

    private static Arguments spoiled(String name, Consumer<Map<String, Object>> spoil) {
        return Arguments.of(name, spoil);
    }

    private static Map<String, Object> trustedClaims() {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", "https://accounts.google.com");
        claims.put("aud", "my-client-id");
        claims.put("exp", Instant.now().getEpochSecond() + 600);
        claims.put("sub", "Sub-123");
        claims.put("email", "John.Doe@Gmail.com");
        claims.put("email_verified", true);
        return claims;
    }

    // What Google's token endpoint answers: a JWT whose middle part holds the claims
    private static String tokenResponse(Map<String, Object> claims) {
        String payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(JsonMapper.shared().writeValueAsString(claims).getBytes(StandardCharsets.UTF_8));
        return "{\"id_token\":\"header." + payload + ".signature\"}";
    }
}
