package shrinejar.roomscanner_bookingservice.payout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

import shrinejar.roomscanner_bookingservice.payout.model.DuePayout;
import shrinejar.roomscanner_bookingservice.payout.model.TransferResult;
import shrinejar.roomscanner_bookingservice.shared.enums.BookingStatus;
import tools.jackson.databind.json.JsonMapper;

/** The real client against a fake Stripe. */
class StripeClientTest {

    private static final String TRANSFERS_URL = "https://api.stripe.com/v1/transfers";
    private static final UUID PROVIDER = UUID.fromString("7e9b81f4-2b89-4888-acc1-923a5d5261b2");   // bucket 52
    private static final UUID BOOKING_ID = UUID.fromString("3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f");

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer stripe = MockRestServiceServer.bindTo(builder).build();
    private final StripeClient client = client("sk_test_1", "acct_returns");

    private StripeClient client(String secretKey, String returnsAccount) {
        return new StripeClient(new StripeProperties("https://api.stripe.com", secretKey, returnsAccount), JsonMapper.builder().build(), builder);
    }

    private static DuePayout payout(BookingStatus status, int daysTried) {
        return new DuePayout(BOOKING_ID, PROVIDER, status, "order-1", "guest-1", "pi_1", 20_010, "USD", daysTried);
    }

    private static ResponseCreator error(int status, String type, String code) {
        return withStatus(HttpStatusCode.valueOf(status)).contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\": {\"type\": \"%s\", \"code\": \"%s\", \"message\": \"Not possible\"}}".formatted(type, code));
    }

    /** What is in the form that Stripe gets. */
    private List<String> sentForm(BookingStatus status) {
        List<String> fields = new ArrayList<>();
        stripe.expect(requestTo(TRANSFERS_URL)).andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "Bearer sk_test_1"))
            .andExpect(header("Idempotency-Key", "return-" + BOOKING_ID + "-0"))
            .andExpect(request -> {
                for (String field : ((MockClientHttpRequest) request).getBodyAsString().split("&")) {
                    fields.add(URLDecoder.decode(field, StandardCharsets.UTF_8));
                }
            })
            .andRespond(withSuccess("{\"id\": \"tr_1\", \"object\": \"transfer\"}", MediaType.APPLICATION_JSON));

        assertThat(client.sendBack(payout(status, 0))).isEqualTo(TransferResult.sent("tr_1"));
        stripe.verify();
        return fields;
    }

    @Test
    void theWholePaymentGoesToTheReturnsAccount() {
        assertThat(sentForm(BookingStatus.CANCELLED)).containsExactlyInAnyOrder("amount=20010", "currency=usd", "destination=acct_returns",
            "transfer_group=order-1", "metadata[system]=pp", "metadata[cpOrderId]=order-1", "metadata[customerId]=guest-1",
            "metadata[paymentRef]=pi_1", "metadata[bookingRef]=52-" + BOOKING_ID);
    }

    @Test
    void aRefusedOrderHasNoBookingToName() {
        assertThat(sentForm(BookingStatus.REJECTED)).contains("transfer_group=order-1").noneMatch(field -> field.contains("bookingRef"));
    }

    @ParameterizedTest
    @CsvSource({"400, invalid_request_error, balance_insufficient", "400, invalid_request_error, account_invalid", "404, invalid_request_error, resource_missing"})
    void whatStripeRefusesHasFailedWithItsReason(int status, String type, String code) {
        stripe.expect(requestTo(TRANSFERS_URL)).andRespond(error(status, type, code));

        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.refused(code));
        assertThat(TransferResult.refused(code).failureReason()).isEqualTo("payout_failed: " + code);
    }

    @Test
    void aRefusalWithoutACodeNamesItsType() {
        stripe.expect(requestTo(TRANSFERS_URL)).andRespond(withStatus(HttpStatusCode.valueOf(400)).contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\": {\"type\": \"invalid_request_error\", \"message\": \"Not possible\"}}"));

        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.refused("invalid_request_error"));
    }

    @ParameterizedTest
    @CsvSource({
        "401, invalid_request_error", "403, invalid_request_error", "409, idempotency_error", "429, rate_limit_error",
        "400, idempotency_error", "500, api_error", "503, api_error"})
    void withoutAClearAnswerItStaysPending(int status, String type) {
        stripe.expect(requestTo(TRANSFERS_URL)).andRespond(error(status, type, "x"));

        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.notKnown());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "<html>Bad gateway</html>"})
    void anAnswerThatIsNotStripesStaysPending(String body) {
        stripe.expect(requestTo(TRANSFERS_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.notKnown());

        stripe.reset();
        stripe.expect(requestTo(TRANSFERS_URL)).andRespond(withStatus(HttpStatusCode.valueOf(400)).body(body));
        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.notKnown());
    }

    @Test
    void afterATimeoutTheSameKeyIsSentAgain() {
        stripe.expect(requestTo(TRANSFERS_URL)).andExpect(header("Idempotency-Key", "return-" + BOOKING_ID + "-0"))
            .andRespond(withException(new SocketTimeoutException()));
        stripe.expect(requestTo(TRANSFERS_URL)).andExpect(header("Idempotency-Key", "return-" + BOOKING_ID + "-0"))
            .andRespond(withSuccess("{\"id\": \"tr_1\"}", MediaType.APPLICATION_JSON));

        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.notKnown());
        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.sent("tr_1"));
        stripe.verify();
    }

    private void lookingForEarlierTransfersFinds(String transfers) {
        stripe.expect(requestTo(TRANSFERS_URL + "?transfer_group=order-1&limit=100")).andExpect(method(HttpMethod.GET))
            .andExpect(header("Authorization", "Bearer sk_test_1"))
            .andRespond(withSuccess("{\"object\": \"list\", \"data\": [%s]}".formatted(transfers), MediaType.APPLICATION_JSON));
    }

    @Test
    void aDayLaterATransferWeNeverHeardAboutIsNotSentAgain() {
        lookingForEarlierTransfersFinds("""
            {"id": "tr_cp", "metadata": {}}, {"id": "tr_1", "metadata": {"system": "pp"}}""");

        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 1))).isEqualTo(TransferResult.sent("tr_1"));
        stripe.verify();
    }

    @Test
    void aDayLaterWithoutATransferItIsSentWithANewKey() {
        lookingForEarlierTransfersFinds("{\"id\": \"tr_cp\", \"metadata\": {\"system\": \"cp\"}}");
        stripe.expect(requestTo(TRANSFERS_URL)).andExpect(method(HttpMethod.POST)).andExpect(header("Idempotency-Key", "return-" + BOOKING_ID + "-1"))
            .andRespond(withSuccess("{\"id\": \"tr_2\"}", MediaType.APPLICATION_JSON));

        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 1))).isEqualTo(TransferResult.sent("tr_2"));
        stripe.verify();
    }

    @Test
    void whenStripeCannotSayWhatWasSentNothingIsSent() {
        stripe.expect(requestTo(TRANSFERS_URL + "?transfer_group=order-1&limit=100")).andRespond(error(400, "invalid_request_error", "x"));
        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 1))).isEqualTo(TransferResult.notKnown());

        stripe.reset();
        stripe.expect(requestTo(TRANSFERS_URL + "?transfer_group=order-1&limit=100")).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertThat(client.sendBack(payout(BookingStatus.CANCELLED, 1))).isEqualTo(TransferResult.notKnown());
        stripe.verify();
    }

    @Test
    void withoutTheSettingsStripeIsNotAsked() {
        assertThat(client("", "acct_returns").sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.notKnown());
        assertThat(client("sk_test_1", "").sendBack(payout(BookingStatus.CANCELLED, 0))).isEqualTo(TransferResult.notKnown());
        stripe.verify();
    }
}
