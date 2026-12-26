package shrinejar.roomscanner_accountservice.account.lib;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import shrinejar.roomscanner_accountservice.account.config.StripeProperties;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Creates the payment page of the PMS subscription and reads the messages that Stripe sends about it. */
@Component
@EnableConfigurationProperties(StripeProperties.class)
public class StripeClient {

    public static final int PRICE = 20000;   // in cents: USD 200
    public static final String CURRENCY = "usd";

    private static final Logger log = LoggerFactory.getLogger(StripeClient.class);

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CHECKOUT_URL = "https://api.stripe.com/v1/checkout/sessions";
    // Tells these payments apart from any others on the same Stripe account
    private static final String PURPOSE = "pms-subscription";
    // An older message may be a recorded one that somebody sends again
    private static final Duration MAX_MESSAGE_AGE = Duration.ofMinutes(5);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    // Shorter than the API Gateway's 20 s, so the provider gets our answer and not the gateway's
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(12);

    private final StripeProperties stripeProperties;
    private final RestClient restClient;

    @Autowired
    StripeClient(StripeProperties stripeProperties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);

        this.stripeProperties = stripeProperties;
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    // Constructor for automated testing
    StripeClient(StripeProperties stripeProperties, RestClient.Builder builder) {
        this.stripeProperties = stripeProperties;
        this.restClient = builder.build();
    }

    // Returns the address of Stripe's payment page
    public String createCheckout(UUID accountId, String email, String returnUrl) {
        if (FieldFormatToolset.isBlank(stripeProperties.secretKey())) {
            log.error("The PMS subscription cannot be bought: set STRIPE_SECRET_KEY");
            throw unavailable();
        }

        // One payment for one year. Nothing renews by itself
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("mode", "payment");
        form.add("line_items[0][quantity]", "1");
        form.add("line_items[0][price_data][currency]", CURRENCY);
        form.add("line_items[0][price_data][unit_amount]", String.valueOf(PRICE));
        form.add("line_items[0][price_data][product_data][name]", "RoomScanner PMS subscription (1 year)");
        // Always charge in USD, never in the visitor's own currency
        form.add("adaptive_pricing[enabled]", "false");
        form.add("client_reference_id", accountId.toString());
        form.add("metadata[purpose]", PURPOSE);
        form.add("customer_email", email);
        form.add("success_url", addStatus(returnUrl, "success"));
        form.add("cancel_url", addStatus(returnUrl, "cancelled"));

        String body;
        try {
            body = restClient.post()
                .uri(CHECKOUT_URL)
                .headers(headers -> headers.setBearerAuth(stripeProperties.secretKey()))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(String.class);
        } catch (HttpClientErrorException e) {
            // Stripe refused the request: the key or the form is wrong
            throw e;
        } catch (RestClientException e) {
            // Stripe is down or too slow. A read timeout arrives here too
            log.warn("Stripe is unavailable: {}", e.toString());
            throw unavailable();
        }
        return JSON.readTree(body).path("url").asString();
    }

    // Empty when the message is genuine but does not report a finished PMS payment
    public Optional<PmsPayment> readPayment(byte[] body, String signature) {
        checkSignature(body, signature);

        JsonNode event = JSON.readTree(body);
        JsonNode checkout = event.path("data").path("object");

        // Slow payment methods complete the checkout first and report the payment later
        String type = event.path("type").asString("");
        if (!type.equals("checkout.session.completed") && !type.equals("checkout.session.async_payment_succeeded")) {
            return Optional.empty();
        }
        if (!checkout.path("metadata").path("purpose").asString("").equals(PURPOSE)
            || !checkout.path("payment_status").asString("").equals("paid")) {
            return Optional.empty();
        }

        String checkoutId = checkout.path("id").asString("");
        if (checkout.path("amount_total").asInt(0) != PRICE || !checkout.path("currency").asString("").equals(CURRENCY)) {
            log.error("Payment {} was not counted: it is not the price of the PMS subscription", checkoutId);
            return Optional.empty();
        }

        return Optional.of(new PmsPayment(
            UUID.fromString(checkout.path("client_reference_id").asString("")),
            checkoutId,
            Instant.ofEpochSecond(event.path("created").asLong())));
    }

    // The header looks like "t=1700000000,v1=abc...,v0=...". It can hold more than one v1 while the secret is being replaced
    private void checkSignature(byte[] body, String signature) {
        if (FieldFormatToolset.isBlank(stripeProperties.webhookSecret())) {
            log.error("Stripe's messages cannot be checked: set STRIPE_WEBHOOK_SECRET");
            throw unavailable();
        }

        String timestamp = "";
        for (String part : signature.split(",")) {
            if (part.startsWith("t=")) {
                timestamp = part.substring(2);
            }
        }
        if (!timestamp.matches("\\d{1,12}")
            || Instant.ofEpochSecond(Long.parseLong(timestamp)).isBefore(Instant.now().minus(MAX_MESSAGE_AGE))) {
            throw wrongSignature();
        }

        byte[] expected = signMessage(timestamp, body).getBytes(StandardCharsets.UTF_8);
        for (String part : signature.split(",")) {
            // isEqual always takes the same time, so the time does not tell how much of a guess was right
            if (part.startsWith("v1=") && MessageDigest.isEqual(expected, part.substring(3).getBytes(StandardCharsets.UTF_8))) {
                return;
            }
        }
        throw wrongSignature();
    }

    // The HMAC-SHA256 of the time, a dot and the body exactly as it arrived
    private String signMessage(String timestamp, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(stripeProperties.webhookSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Every Java version has HmacSHA256", e);
        }
    }

    // Tells the return page how the payment page was left
    private static String addStatus(String returnUrl, String status) {
        return UriComponentsBuilder.fromUriString(returnUrl).replaceQueryParam("status", status).build().toUriString();
    }

    private static ResponseStatusException wrongSignature() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "The Stripe signature is missing, wrong or too old");
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The PMS subscription is temporarily unavailable. Please try again later");
    }
}
