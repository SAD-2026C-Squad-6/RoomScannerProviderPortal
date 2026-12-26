package shrinejar.roomscanner_accountservice.account.model;

import java.time.Instant;
import java.util.List;

/** The PMS subscription columns of an account. Both dates are null until the first payment. */
public record PmsSubscriptionModel(
    Instant startsAt,
    Instant endsAt,
    List<String> checkoutIds) {   // the Stripe payments already counted

    public static final PmsSubscriptionModel NONE = new PmsSubscriptionModel(null, null, List.of());

    public boolean isActive(Instant now) {
        return endsAt != null && now.isBefore(endsAt);
    }
}
