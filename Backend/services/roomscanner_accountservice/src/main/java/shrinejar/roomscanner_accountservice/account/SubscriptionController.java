package shrinejar.roomscanner_accountservice.account;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_accountservice.account.dto.CheckoutRequest;
import shrinejar.roomscanner_accountservice.account.dto.CheckoutResponse;
import shrinejar.roomscanner_accountservice.account.dto.PmsSubscriptionResponse;

@RestController
@RequestMapping("/api/v1/account")
class SubscriptionController {

    // Set by the API Gateway from the access token. A client's own value never gets through
    private static final String PROVIDER_ID_HEADER = "X-Provider-Id";

    private final SubscriptionInternalApi subscriptionInternalApi;

    SubscriptionController(SubscriptionInternalApi subscriptionInternalApi) {
        this.subscriptionInternalApi = subscriptionInternalApi;
    }

    @GetMapping("/me/pms-subscription")
    PmsSubscriptionResponse getSubscription(@RequestHeader(PROVIDER_ID_HEADER) UUID accountId) {
        return subscriptionInternalApi.getSubscription(accountId);
    }

    @PostMapping("/me/pms-subscription/checkout")
    CheckoutResponse startCheckout(@RequestHeader(PROVIDER_ID_HEADER) UUID accountId, @RequestBody CheckoutRequest request) {
        return subscriptionInternalApi.startCheckout(accountId, request);
    }

    /**
     * Called by Stripe, not by a signed-in provider. The body stays as bytes, because the signature covers it
     * exactly as it was sent.
     */
    @PostMapping("/stripe-webhook")
    void handleStripeEvent(@RequestHeader("Stripe-Signature") String signature, @RequestBody byte[] body) {
        subscriptionInternalApi.handleStripeEvent(body, signature);
    }
}
