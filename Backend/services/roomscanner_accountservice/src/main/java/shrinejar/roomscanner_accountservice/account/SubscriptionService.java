package shrinejar.roomscanner_accountservice.account;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.config.StripeProperties;
import shrinejar.roomscanner_accountservice.account.dto.CheckoutRequest;
import shrinejar.roomscanner_accountservice.account.dto.CheckoutResponse;
import shrinejar.roomscanner_accountservice.account.dto.PmsSubscriptionResponse;
import shrinejar.roomscanner_accountservice.account.dto.PmsSubscriptionResponse.Price;
import shrinejar.roomscanner_accountservice.account.lib.PmsPayment;
import shrinejar.roomscanner_accountservice.account.lib.StripeClient;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.account.model.PmsSubscriptionModel;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.enums.PmsStatus;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;

/** Sells the yearly PMS subscription. Only a signed message from Stripe starts it, never the provider's browser. */
@Service
class SubscriptionService implements SubscriptionInternalApi {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);

    // The account can move to another shard between looking it up and saving, so it is looked up twice at most
    private static final int TRIES = 2;

    private final AccountDirectoryRepository accountDirectoryRepository;
    private final AccountRepository accountRepository;
    private final StripeClient stripeClient;
    private final StripeProperties stripeProperties;

    SubscriptionService(
        AccountDirectoryRepository accountDirectoryRepository,
        AccountRepository accountRepository,
        StripeClient stripeClient,
        StripeProperties stripeProperties
    ) {
        this.accountDirectoryRepository = accountDirectoryRepository;
        this.accountRepository = accountRepository;
        this.stripeClient = stripeClient;
        this.stripeProperties = stripeProperties;
    }

    @Override
    public PmsSubscriptionResponse getSubscription(UUID accountId) {
        PmsSubscriptionModel subscription = findLatestAccount(accountId).pmsSubscription();
        return new PmsSubscriptionResponse(
            getStatus(subscription),
            subscription.startsAt(),
            subscription.endsAt(),
            new Price(StripeClient.PRICE, StripeClient.CURRENCY.toUpperCase(Locale.ROOT)));
    }

    @Override
    public CheckoutResponse startCheckout(UUID accountId, CheckoutRequest request) {
        if (FieldFormatToolset.isBlank(request.returnUrl())) {
            throw FieldErrorsException.invalid(List.of(new FieldError("returnUrl", "REQUIRED", "Required")));
        }
        // Stripe sends the provider back to this address, so it must be a page of our own portal
        if (!isPortalUrl(request.returnUrl())) {
            throw FieldErrorsException.invalid(List.of(
                new FieldError("returnUrl", "INVALID_VALUE", "Must be a page of the Provider Portal")));
        }

        AccountModel account = findLatestAccount(accountId);
        if (account.pmsSubscription().isActive(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The PMS subscription is already active");
        }

        return new CheckoutResponse(stripeClient.createCheckout(accountId, account.email(), request.returnUrl()));
    }

    @Override
    public void handleStripeEvent(byte[] body, String signature) {
        Optional<PmsPayment> payment = stripeClient.readPayment(body, signature);
        if (payment.isEmpty()) {
            return;
        }
        savePayment(payment.get());
    }

    // Worked out from the end date, so nothing has to run when a subscription expires
    private PmsStatus getStatus(PmsSubscriptionModel subscription) {
        if (subscription.endsAt() == null) {
            return PmsStatus.NONE;
        }
        return subscription.isActive(Instant.now()) ? PmsStatus.ACTIVE : PmsStatus.EXPIRED;
    }

    private void savePayment(PmsPayment payment) {
        for (int i = 0; i < TRIES; i++) {
            // Ask the directory itself, not the cache, so the shard is the latest
            Optional<AccountDirectoryEntryModel> entry = accountDirectoryRepository.findById(payment.accountId());
            if (entry.isEmpty()) {
                break;
            }

            short shardId = entry.get().shardId();
            if (accountRepository.addPmsYear(shardId, payment.accountId(), payment.checkoutId(), payment.paidAt())) {
                log.info("Payment {} added a PMS year to account {}", payment.checkoutId(), payment.accountId());
                return;
            }
            // The account is there, so this payment was already counted
            if (accountRepository.findById(shardId, payment.accountId()).isPresent()) {
                return;
            }
        }

        // Answers 500, so Stripe sends the message again later
        throw new IllegalStateException("Payment " + payment.checkoutId() + " could not be added to account " + payment.accountId());
    }

    private AccountModel findLatestAccount(UUID accountId) {
        for (int i = 0; i < TRIES; i++) {
            Optional<AccountDirectoryEntryModel> entry = accountDirectoryRepository.findById(accountId);
            if (entry.isEmpty()) {
                break;
            }
            Optional<AccountModel> account = accountRepository.findById(entry.get().shardId(), accountId);
            if (account.isPresent()) {
                return account.get();
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This account no longer exists");
    }

    // Compares the parts: a check of how the text starts would accept http://localhost.evil.com
    private boolean isPortalUrl(String returnUrl) {
        URI portal = URI.create(stripeProperties.portalUrl());
        URI address;
        try {
            address = new URI(returnUrl);
        } catch (URISyntaxException e) {
            return false;
        }
        return portal.getScheme().equalsIgnoreCase(address.getScheme())
            && portal.getHost().equalsIgnoreCase(address.getHost())
            && portal.getPort() == address.getPort();
    }
}
