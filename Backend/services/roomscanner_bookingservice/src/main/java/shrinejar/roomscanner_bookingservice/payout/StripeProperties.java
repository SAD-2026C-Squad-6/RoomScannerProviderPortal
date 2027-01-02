package shrinejar.roomscanner_bookingservice.payout;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param returnsAccount the Stripe account (acct_...) that gets every guest's money back */
@ConfigurationProperties("app.stripe")
record StripeProperties(
    String apiUrl,
    String secretKey,
    String returnsAccount) {}
