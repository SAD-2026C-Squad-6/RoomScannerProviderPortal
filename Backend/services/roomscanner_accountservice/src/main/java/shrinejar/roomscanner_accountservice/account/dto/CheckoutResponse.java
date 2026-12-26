package shrinejar.roomscanner_accountservice.account.dto;

/** @param checkoutUrl Stripe's payment page, which the frontend opens */
public record CheckoutResponse(String checkoutUrl) {}
