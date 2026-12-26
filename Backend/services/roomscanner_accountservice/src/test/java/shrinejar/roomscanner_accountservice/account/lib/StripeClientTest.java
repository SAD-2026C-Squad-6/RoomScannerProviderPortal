package shrinejar.roomscanner_accountservice.account.lib;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.config.StripeProperties;

/** The real client against a fake Stripe, and messages signed the way Stripe signs them. */
class StripeClientTest {

    private static final String CHECKOUT_URL = "https://api.stripe.com/v1/checkout/sessions";
    private static final String SECRET = "whsec_test";
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final String RETURN_URL = "http://localhost:3000/profile/pms/return";
    private static final String PAID = """
        {"type":"checkout.session.completed","created":1700000000,"data":{"object":{"id":"cs_1","client_reference_id":"%s",
        "metadata":{"purpose":"pms-subscription"},"payment_status":"paid","amount_total":20000,"currency":"usd"}}}
        """.formatted(ACCOUNT_ID);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer stripe = MockRestServiceServer.bindTo(builder).build();
    private final StripeClient client = new StripeClient(new StripeProperties("sk_test_1", SECRET, "http://localhost:3000"), builder);

    private String sentForm;

    // ---------- the payment page ----------

    @Test
    void createsAOneTimeCheckoutOf200Usd() {
        stripe.expect(requestTo(CHECKOUT_URL)).andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "Bearer sk_test_1"))
            .andExpect(request -> sentForm = ((MockClientHttpRequest) request).getBodyAsString())
            .andRespond(withSuccess("{\"id\":\"cs_1\",\"url\":\"https://checkout.stripe.com/c/pay/cs_1\"}", MediaType.APPLICATION_JSON));

        assertThat(client.createCheckout(ACCOUNT_ID, "lan+a@gmail.com", RETURN_URL + "?from=profile&status=old"))
            .isEqualTo("https://checkout.stripe.com/c/pay/cs_1");

        List<String> fields = List.of(sentForm.split("&")).stream().map(field -> URLDecoder.decode(field, StandardCharsets.UTF_8)).toList();
        assertThat(fields).contains(
            "mode=payment",
            "line_items[0][quantity]=1",
            "line_items[0][price_data][currency]=usd",
            "line_items[0][price_data][unit_amount]=20000",
            "adaptive_pricing[enabled]=false",
            "client_reference_id=" + ACCOUNT_ID,
            "metadata[purpose]=pms-subscription",
            "customer_email=lan+a@gmail.com",
            "success_url=" + RETURN_URL + "?from=profile&status=success",
            "cancel_url=" + RETURN_URL + "?from=profile&status=cancelled");
    }

    @Test
    void anUnreachableStripeIsUnavailable() {
        stripe.expect(requestTo(CHECKOUT_URL)).andRespond(withServerError());
        assertCheckoutUnavailable(client);

        stripe.reset();
        stripe.expect(requestTo(CHECKOUT_URL)).andRespond(withException(new SocketTimeoutException()));
        assertCheckoutUnavailable(client);
    }

    @Test
    void aMissingKeyIsUnavailableAndStripeIsNotCalled() {
        assertCheckoutUnavailable(new StripeClient(new StripeProperties("", SECRET, ""), builder));
        stripe.verify();
    }

    @Test
    void aRefusedKeyIsOurOwnError() {
        stripe.expect(requestTo(CHECKOUT_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.createCheckout(ACCOUNT_ID, "lan@gmail.com", RETURN_URL)).isInstanceOf(HttpClientErrorException.class);
    }

    // ---------- Stripe's messages ----------

    @Test
    void readsAFinishedPayment() {
        assertThat(read(PAID)).contains(new PmsPayment(ACCOUNT_ID, "cs_1", Instant.ofEpochSecond(1700000000)));
        // Slow payment methods
        assertThat(read(PAID.replace("session.completed", "session.async_payment_succeeded"))).isPresent();
    }

    @Test
    void ignoresEveryOtherMessage() {
        assertThat(read(PAID.replace("session.completed", "session.expired"))).isEmpty();
        assertThat(read(PAID.replace("session.completed", "session.async_payment_failed"))).isEmpty();
        assertThat(read(PAID.replace("\"paid\"", "\"unpaid\""))).isEmpty();
        assertThat(read(PAID.replace("pms-subscription", "booking"))).isEmpty();
        assertThat(read(PAID.replace("20000", "100"))).isEmpty();
        assertThat(read(PAID.replace("\"usd\"", "\"vnd\""))).isEmpty();
        assertThat(read("{\"type\":\"customer.created\"}")).isEmpty();
    }

    @Test
    void refusesAWrongSignature() {
        long now = Instant.now().getEpochSecond();
        String good = sign(SECRET, now, PAID);

        assertRefused(PAID, "t=" + now + ",v1=" + sign("whsec_other", now, PAID));
        assertRefused(PAID.replace("paid", "PAID"), "t=" + now + ",v1=" + good);   // body changed
        assertRefused(PAID, "t=" + (now - 1) + ",v1=" + good);                    // time changed
        assertRefused(PAID, "t=" + now + ",v0=" + good);                          // v0 is not a real signature
        assertRefused(PAID, "t=" + now);
        assertRefused(PAID, "v1=" + good);
        assertRefused(PAID, "t=abc,v1=" + good);
        assertRefused(PAID, "");
    }

    @Test
    void refusesAnOldMessage() {
        long old = Instant.now().getEpochSecond() - 301;
        assertRefused(PAID, "t=" + old + ",v1=" + sign(SECRET, old, PAID));

        long recent = Instant.now().getEpochSecond() - 240;
        assertThat(client.readPayment(PAID.getBytes(StandardCharsets.UTF_8), "t=" + recent + ",v1=" + sign(SECRET, recent, PAID))).isPresent();
    }

    @Test
    void oneMatchingSignatureIsEnough() {
        long now = Instant.now().getEpochSecond();
        String header = "t=" + now + ",v1=" + sign("whsec_other", now, PAID) + ",v1=" + sign(SECRET, now, PAID) + ",v0=abc";

        assertThat(client.readPayment(PAID.getBytes(StandardCharsets.UTF_8), header)).isPresent();
    }

    @Test
    void withoutTheWebhookSecretNoMessageIsAccepted() {
        StripeClient unset = new StripeClient(new StripeProperties("sk_test_1", "", ""), builder);

        assertThatThrownBy(() -> unset.readPayment(PAID.getBytes(StandardCharsets.UTF_8), "t=1,v1=a"))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    private Optional<PmsPayment> read(String body) {
        long now = Instant.now().getEpochSecond();
        return client.readPayment(body.getBytes(StandardCharsets.UTF_8), "t=" + now + ",v1=" + sign(SECRET, now, body));
    }

    private void assertRefused(String body, String signature) {
        assertThatThrownBy(() -> client.readPayment(body.getBytes(StandardCharsets.UTF_8), signature)).as(signature)
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private static void assertCheckoutUnavailable(StripeClient client) {
        assertThatThrownBy(() -> client.createCheckout(ACCOUNT_ID, "lan@gmail.com", RETURN_URL))
            .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    private static String sign(String secret, long time, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((time + "." + body).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
