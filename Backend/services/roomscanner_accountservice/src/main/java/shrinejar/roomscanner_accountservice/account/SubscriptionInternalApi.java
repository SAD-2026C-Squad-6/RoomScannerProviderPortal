package shrinejar.roomscanner_accountservice.account;

import java.util.UUID;

import shrinejar.roomscanner_accountservice.account.dto.CheckoutRequest;
import shrinejar.roomscanner_accountservice.account.dto.CheckoutResponse;
import shrinejar.roomscanner_accountservice.account.dto.PmsSubscriptionResponse;

interface SubscriptionInternalApi {

    PmsSubscriptionResponse getSubscription(UUID accountId);

    CheckoutResponse startCheckout(UUID accountId, CheckoutRequest request);

    void handleStripeEvent(byte[] body, String signature);
}
