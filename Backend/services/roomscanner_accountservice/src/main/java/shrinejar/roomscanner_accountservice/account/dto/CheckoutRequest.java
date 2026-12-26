package shrinejar.roomscanner_accountservice.account.dto;

/**
 * Starts buying the PMS subscription.
 *
 * @param returnUrl the Provider Portal page that Stripe sends the provider back to
 */
public record CheckoutRequest(String returnUrl) {}
