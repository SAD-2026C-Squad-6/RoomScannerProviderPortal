package shrinejar.roomscanner_accountservice.account;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.config.StripeProperties;
import shrinejar.roomscanner_accountservice.account.lib.PmsPayment;
import shrinejar.roomscanner_accountservice.account.lib.StripeClient;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.account.model.PmsSubscriptionModel;
import shrinejar.roomscanner_accountservice.shared.GlobalExceptionHandler;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.ProviderType;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

/** The endpoints with the real controller, service and exception handler; Stripe and the databases are faked. */
class SubscriptionControllerTest {

    private static final String SUBSCRIPTION = "/api/v1/account/me/pms-subscription";
    private static final String CHECKOUT = "/api/v1/account/me/pms-subscription/checkout";
    private static final String WEBHOOK = "/api/v1/account/stripe-webhook";
    private static final String RETURN_URL = "http://localhost:3000/profile/pms/return";
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final short VN = 1;
    private static final short AU = 2;
    private static final Instant PAID_AT = Instant.ofEpochSecond(1700000000);
    // Not UTF-8, so it only arrives unchanged when it is never turned into text
    private static final byte[] BODY = {'{', (byte) 0xff, ' ', '}'};

    private final AccountDirectoryRepository directory = mock(AccountDirectoryRepository.class);
    private final AccountRepository shards = mock(AccountRepository.class);
    private final StripeClient stripe = mock(StripeClient.class);

    private final MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new SubscriptionController(new SubscriptionService(directory, shards, stripe,
            new StripeProperties("sk", "whsec", "http://localhost:3000"))))
        .setControllerAdvice(new GlobalExceptionHandler())
        .build();

    // ---------- status ----------

    @Test
    void aProviderWhoNeverPaidHasNoSubscription() throws Exception {
        storeAccount(PmsSubscriptionModel.NONE);

        // The dates are there with null, not left out
        subscription().andExpect(status().isOk()).andExpect(content().json("""
            {"status":"NONE","periodStart":null,"periodEnd":null,"price":{"amount":20000,"currency":"USD"}}
            """, JsonCompareMode.STRICT));
    }

    @Test
    void anActiveSubscriptionShowsItsPeriod() throws Exception {
        storeAccount(new PmsSubscriptionModel(PAID_AT, Instant.parse("2999-01-01T00:00:00Z"), List.of("cs_1")));

        subscription().andExpect(status().isOk()).andExpect(content().json("""
            {"status":"ACTIVE","periodStart":"2023-11-14T22:13:20Z","periodEnd":"2999-01-01T00:00:00Z",
             "price":{"amount":20000,"currency":"USD"}}
            """, JsonCompareMode.STRICT));
    }

    @Test
    void aSubscriptionExpiresAtItsEndDateAndKeepsShowingIt() throws Exception {
        storeAccount(endingAt(Instant.now().plusSeconds(60)));
        subscription().andExpect(jsonPath("$.status").value("ACTIVE"));

        Instant end = Instant.now().minusSeconds(1);
        storeAccount(endingAt(end));
        subscription().andExpect(jsonPath("$.status").value("EXPIRED")).andExpect(jsonPath("$.periodEnd").value(end.toString()));
    }

    @Test
    void theSubscriptionOfAnUnknownAccountIsNotFound() throws Exception {
        subscription().andExpect(status().isNotFound());
    }

    // ---------- checkout ----------

    @Test
    void aNewProviderGetsThePaymentPage() throws Exception {
        storeAccount(PmsSubscriptionModel.NONE);
        when(stripe.createCheckout(ACCOUNT_ID, "lan@gmail.com", RETURN_URL)).thenReturn("https://checkout.stripe.com/c/pay/cs_1");

        checkout(RETURN_URL).andExpect(status().isOk())
            .andExpect(jsonPath("$.checkoutUrl").value("https://checkout.stripe.com/c/pay/cs_1"));
    }

    @Test
    void anExpiredSubscriptionCanBeBoughtAgain() throws Exception {
        storeAccount(endingAt(Instant.now().minusSeconds(1)));

        checkout(RETURN_URL).andExpect(status().isOk());
        verify(stripe).createCheckout(ACCOUNT_ID, "lan@gmail.com", RETURN_URL);
    }

    @Test
    void anActiveSubscriptionIsAConflict() throws Exception {
        storeAccount(endingAt(Instant.now().plusSeconds(60)));

        checkout(RETURN_URL).andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("The PMS subscription is already active"));
        verifyNoInteractions(stripe);
    }

    @Test
    void theReturnAddressMustBeAPageOfThePortal() throws Exception {
        for (String address : List.of("http://evil.com/profile", "http://localhost.evil.com:3000/", "http://localhost:3000@evil.com/",
                "https://localhost:3000/", "http://localhost/", "http://localhost:3001/", "/profile", "//evil.com",
                "javascript:alert(1)", "http://local host:3000/", "http://localhost:3000/{CHECKOUT_SESSION_ID}")) {
            checkout(address).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.returnUrl.code").value("INVALID_VALUE"));
        }
        checkout(" ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.returnUrl.code").value("REQUIRED"));
        mvc.perform(post(CHECKOUT).header("X-Provider-Id", ACCOUNT_ID).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.returnUrl.code").value("REQUIRED"));
        verifyNoInteractions(stripe);
    }

    @Test
    void anUnknownAccountIsNotFound() throws Exception {
        checkout(RETURN_URL).andExpect(status().isNotFound());
        verifyNoInteractions(stripe);
    }

    @Test
    void checkoutFindsAnAccountThatJustMoved() throws Exception {
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(entry(VN)), Optional.of(entry(AU)));
        when(shards.findById(AU, ACCOUNT_ID)).thenReturn(Optional.of(account(PmsSubscriptionModel.NONE)));

        checkout(RETURN_URL).andExpect(status().isOk());
    }

    // ---------- webhook ----------

    @Test
    void aPaymentAddsAYear() throws Exception {
        reportPayment();
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(entry(VN)));
        when(shards.addPmsYear(VN, ACCOUNT_ID, "cs_1", PAID_AT)).thenReturn(true);

        webhook().andExpect(status().isOk());
        verify(shards, times(1)).addPmsYear(anyShort(), any(), any(), any());
    }

    @Test
    void aRepeatedPaymentIsAcceptedOnce() throws Exception {
        reportPayment();
        storeAccount(endingAt(PAID_AT.plus(Duration.ofDays(365))));

        // 200, or Stripe would keep sending it
        webhook().andExpect(status().isOk());
        verify(shards, times(1)).addPmsYear(anyShort(), any(), any(), any());
    }

    @Test
    void aPaymentFollowsAnAccountThatJustMoved() throws Exception {
        reportPayment();
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(entry(VN)), Optional.of(entry(AU)));
        when(shards.addPmsYear(AU, ACCOUNT_ID, "cs_1", PAID_AT)).thenReturn(true);

        webhook().andExpect(status().isOk());
        verify(shards).addPmsYear(AU, ACCOUNT_ID, "cs_1", PAID_AT);
    }

    @Test
    void aPaymentThatCannotBeSavedIsSentAgainByStripe() throws Exception {
        reportPayment();
        webhook().andExpect(status().isInternalServerError());   // no such account

        when(directory.findById(ACCOUNT_ID)).thenThrow(new DataAccessResourceFailureException("down"));
        webhook().andExpect(status().isServiceUnavailable());
    }

    @Test
    void otherMessagesAreAcceptedAndChangeNothing() throws Exception {
        when(stripe.readPayment(any(), any())).thenReturn(Optional.empty());

        webhook().andExpect(status().isOk());
        verifyNoInteractions(directory, shards);
    }

    @Test
    void aWrongOrMissingSignatureIsRefused() throws Exception {
        when(stripe.readPayment(any(), eq("t=1,v1=a"))).thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST));
        webhook().andExpect(status().isBadRequest());

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isBadRequest());
        verify(shards, never()).addPmsYear(anyShort(), any(), any(), any());
    }

    private void reportPayment() {
        when(stripe.readPayment(BODY, "t=1,v1=a")).thenReturn(Optional.of(new PmsPayment(ACCOUNT_ID, "cs_1", PAID_AT)));
    }

    private void storeAccount(PmsSubscriptionModel subscription) {
        when(directory.findById(ACCOUNT_ID)).thenReturn(Optional.of(entry(VN)));
        when(shards.findById(VN, ACCOUNT_ID)).thenReturn(Optional.of(account(subscription)));
    }

    private ResultActions subscription() throws Exception {
        return mvc.perform(get(SUBSCRIPTION).header("X-Provider-Id", ACCOUNT_ID));
    }

    private ResultActions checkout(String returnUrl) throws Exception {
        return mvc.perform(post(CHECKOUT).header("X-Provider-Id", ACCOUNT_ID).contentType(MediaType.APPLICATION_JSON)
            .content("{\"returnUrl\":\"" + returnUrl + "\"}"));
    }

    private ResultActions webhook() throws Exception {
        return mvc.perform(post(WEBHOOK).header("Stripe-Signature", "t=1,v1=a")
            .contentType("application/json; charset=utf-8").content(BODY));
    }

    private static PmsSubscriptionModel endingAt(Instant end) {
        return new PmsSubscriptionModel(end.minus(Duration.ofDays(365)), end, List.of("cs_1"));
    }

    private static AccountDirectoryEntryModel entry(short shardId) {
        return new AccountDirectoryEntryModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", shardId, null);
    }

    private static AccountModel account(PmsSubscriptionModel subscription) {
        return new AccountModel(ACCOUNT_ID, "lan@gmail.com", "+84", "912345678", "VN", "Acme Stay", "1 Test Street",
            "secret-hash", AuthProvider.LOCAL, Role.USER, true, ProviderType.HOTEL, null, subscription, 3);
    }
}
