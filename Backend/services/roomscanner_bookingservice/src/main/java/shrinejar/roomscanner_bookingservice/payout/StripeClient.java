package shrinejar.roomscanner_bookingservice.payout;

import java.time.Duration;
import java.util.Locale;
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
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import shrinejar.roomscanner_bookingservice.payout.model.DuePayout;
import shrinejar.roomscanner_bookingservice.payout.model.TransferResult;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends a guest's money back as a Stripe transfer to the returns account (payment specification, "Returning money").
 * Asking twice is safe: Stripe sends the money once per key, and every try carries the same key. It may forget a key after
 * 24 hours, so from the second day on we first look for a transfer we never heard about, and use a new key each day.
 */
@Component
@EnableConfigurationProperties(StripeProperties.class)
class StripeClient {

    private static final Logger log = LoggerFactory.getLogger(StripeClient.class);

    // Together shorter than the 30 seconds after which the same return can be taken again
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(12);

    // These say nothing about the transfer: our key is wrong or may not do this, the same request is still running, or
    // there were too many
    private static final Set<Integer> NOT_REFUSED = Set.of(401, 403, 409, 429);

    private final StripeProperties stripeProperties;
    private final JsonMapper jsonMapper;
    private final RestClient restClient;

    @Autowired
    StripeClient(StripeProperties stripeProperties, JsonMapper jsonMapper) {
        this(stripeProperties, jsonMapper, RestClient.builder().requestFactory(withTimeouts()));
    }

    // Constructor for automated testing
    StripeClient(StripeProperties stripeProperties, JsonMapper jsonMapper, RestClient.Builder builder) {
        this.stripeProperties = stripeProperties;
        this.jsonMapper = jsonMapper;
        this.restClient = builder.baseUrl(stripeProperties.apiUrl()).build();
    }

    private static SimpleClientHttpRequestFactory withTimeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }

    TransferResult sendBack(DuePayout payout) {
        if (!StringUtils.hasText(stripeProperties.secretKey()) || !StringUtils.hasText(stripeProperties.returnsAccount())) {
            return notKnown(payout, "set STRIPE_SECRET_KEY and STRIPE_RETURNS_ACCOUNT");
        }
        try {
            String earlierTransfer = payout.daysTried() == 0 ? null : findTransfer(payout);
            return earlierTransfer == null ? transfer(payout) : TransferResult.sent(earlierTransfer);
        } catch (RestClientResponseException ex) {
            // Not the whole answer: for a wrong key it repeats part of that key
            return notKnown(payout, "Stripe answered " + ex.getStatusCode());
        } catch (RestClientException | JacksonException ex) {
            return notKnown(payout, ex.toString());   // a timeout arrives here
        }
    }

    /** Returns null when Stripe has no transfer of ours for this order. */
    private String findTransfer(DuePayout payout) {
        JsonNode answer = read(restClient.get()
            .uri("/v1/transfers?transfer_group={cpOrderId}&limit=100", payout.cpOrderId())
            .headers(headers -> headers.setBearerAuth(stripeProperties.secretKey()))
            .retrieve()
            .body(String.class));
        if (!answer.path("data").isArray()) {
            throw new RestClientException("Stripe's answer has no list of transfers");   // so nothing is sent blindly
        }
        for (JsonNode transfer : answer.path("data")) {
            // The Customer Portal uses the same Stripe account
            if (transfer.path("metadata").path("system").asString("").equals("pp")) {
                return transfer.path("id").asString();
            }
        }
        return null;
    }

    private TransferResult transfer(DuePayout payout) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("amount", String.valueOf(payout.paidAmount()));
        form.add("currency", payout.paidCurrency().toLowerCase(Locale.ROOT));
        form.add("destination", stripeProperties.returnsAccount());
        form.add("transfer_group", payout.cpOrderId());
        form.add("metadata[system]", "pp");
        form.add("metadata[cpOrderId]", payout.cpOrderId());
        form.add("metadata[customerId]", payout.guestId());
        form.add("metadata[paymentRef]", payout.paymentReference());
        if (payout.bookingRef() != null) {
            form.add("metadata[bookingRef]", payout.bookingRef());
        }

        try {
            String body = restClient.post()
                .uri("/v1/transfers")
                .headers(headers -> headers.setBearerAuth(stripeProperties.secretKey()))
                .header("Idempotency-Key", "return-" + payout.bookingId() + "-" + payout.daysTried())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(String.class);
            String transferId = read(body).path("id").asString("");
            return transferId.isEmpty() ? notKnown(payout, "Stripe's answer has no transfer") : TransferResult.sent(transferId);
        } catch (HttpClientErrorException ex) {
            JsonNode error = read(ex.getResponseBodyAsString()).path("error");
            String type = error.path("type").asString("");
            // idempotency_error: an earlier try had other details, such as another returns account, and may have worked
            if (NOT_REFUSED.contains(ex.getStatusCode().value()) || type.isEmpty() || type.equals("idempotency_error")) {
                throw ex;
            }
            log.warn("Stripe refused to send back the payment of order {}: {}", payout.cpOrderId(), error.path("message").asString(""));
            return TransferResult.refused(error.path("code").asString(type));
        }
    }

    private JsonNode read(String body) {
        return body == null ? jsonMapper.missingNode() : jsonMapper.readTree(body);
    }

    private static TransferResult notKnown(DuePayout payout, String reason) {
        log.warn("No answer yet about the return for order {}, will ask again: {}", payout.cpOrderId(), reason);
        return TransferResult.notKnown();
    }
}
