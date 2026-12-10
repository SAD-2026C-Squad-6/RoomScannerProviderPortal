package shrinejar.roomscanner_catalogueservice.discount;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageForm;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageView;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountResult;
import shrinejar.roomscanner_catalogueservice.shared.dto.DiscountPackageSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;
import shrinejar.roomscanner_catalogueservice.shared.event.DiscountPackageCancelled;
import shrinejar.roomscanner_catalogueservice.shared.helper.Report;

/**
 * CAT-8 Premium discount packages (PP-DISCOUNT-S01, S02).
 *
 * Agreed rules to document in the API contract:
 * - A package belongs to one provider and is never edited; to change terms, cancel it and create another.
 * - Booking applies the room's package when it quotes a Premium customer (membership checked at quote time):
 *   PERCENT takes value% off each night; FIXED takes value (minor units) off each night, never below 0.
 * - Cancelling stops the program immediately: it is removed from every room, so new quotes no longer get it.
 *   Bookings already quoted or made keep the price they were given.
 */
@Service
class DiscountService implements DiscountInternalApi, DiscountExternalApi {

    static final int NAME_MAX = 255;
    static final BigDecimal PERCENT_MAX = new BigDecimal("100");
    static final BigDecimal FIXED_MAX = new BigDecimal("9999999999");
    static final Set<String> TYPES = Set.of("PERCENT", "FIXED");
    static final Set<String> CURRENCIES = Set.of("VND", "AUD", "USD");

    private final DiscountRepository discountRepository;
    private final ApplicationEventPublisher eventPublisher;

    DiscountService(DiscountRepository discountRepository, ApplicationEventPublisher eventPublisher) {
        this.discountRepository = discountRepository;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional
    public DiscountResult createPackage(UUID providerId, DiscountPackageForm form) {
        if (form == null) {
            form = new DiscountPackageForm(null, null, null, null);
        }
        Map<String, FieldError> errors = new LinkedHashMap<>();

        String name = form.name() == null ? null : form.name().trim();
        if (name == null || name.isEmpty()) {
            Report.error(errors, "name", "REQUIRED", "Package name is required");
        } else if (name.length() > NAME_MAX) {
            Report.error(errors, "name", "TOO_LONG", "Package name must be at most " + NAME_MAX + " characters");
        }

        String type = upper(form.type());
        String currency = upper(form.currency());
        BigDecimal value = form.value();

        if (type == null) {
            Report.error(errors, "type", "REQUIRED", "Discount type is required");
        } else if (!TYPES.contains(type)) {
            Report.error(errors, "type", "INVALID", "Discount type must be PERCENT or FIXED");
        }

        if (value == null) {
            Report.error(errors, "value", "REQUIRED", "Discount value is required");
        } else if (value.signum() <= 0) {
            Report.error(errors, "value", "OUT_OF_RANGE", "Discount value must be above 0");
        } else if ("PERCENT".equals(type)) {
            if (value.compareTo(PERCENT_MAX) > 0) {
                Report.error(errors, "value", "OUT_OF_RANGE", "A percentage discount must be at most 100");
            } else if (value.stripTrailingZeros().scale() > 2) {
                Report.error(errors, "value", "TOO_PRECISE", "A percentage may have at most two decimals");
            }
        } else if ("FIXED".equals(type)) {
            if (value.stripTrailingZeros().scale() > 0) {
                Report.error(errors, "value", "NOT_WHOLE", "A fixed discount is a whole amount in minor units (cents, or dong for VND)");
            } else if (value.compareTo(FIXED_MAX) > 0) {
                Report.error(errors, "value", "OUT_OF_RANGE", "A fixed discount must be at most " + FIXED_MAX.toPlainString());
            }
        }

        if ("FIXED".equals(type)) {
            if (currency == null) {
                Report.error(errors, "currency", "REQUIRED", "A fixed discount needs a currency");
            } else if (!CURRENCIES.contains(currency)) {
                Report.error(errors, "currency", "INVALID", "Currency must be one of " + CURRENCIES);
            }
        } else if ("PERCENT".equals(type) && currency != null) {
            Report.error(errors, "currency", "NOT_ALLOWED", "A percentage discount has no currency");
        }

        if (!errors.isEmpty()) {
            return DiscountResult.invalid(errors);
        }

        UUID packageId = UUID.randomUUID();
        discountRepository.insert(packageId, providerId, name, type, value, currency);
        return getPackage(providerId, packageId);
    }

    @Override
    public List<DiscountPackageView> listPackages(UUID providerId) {
        return discountRepository.findAllByProvider(providerId);
    }

    @Override
    public DiscountResult getPackage(UUID providerId, UUID packageId) {
        return discountRepository.findByIdAndProvider(packageId, providerId)
            .map(DiscountResult::success)
            .orElseGet(DiscountResult::notFound);
    }

    @Override
    @Transactional
    public DiscountResult cancelPackage(UUID providerId, UUID packageId) {
        Optional<DiscountPackageView> current = discountRepository.findByIdAndProvider(packageId, providerId);
        if (current.isEmpty()) {
            return DiscountResult.notFound();
        }

        // Only the first cancel changes anything; the room module then clears the package from rooms
        if (discountRepository.cancel(packageId, providerId)) {
            eventPublisher.publishEvent(new DiscountPackageCancelled(packageId, providerId));
        }
        return getPackage(providerId, packageId);
    }

    @Override
    public Optional<DiscountPackageSummary> findPackage(UUID packageId) {
        return packageId == null ? Optional.empty() : discountRepository.findSummary(packageId);
    }

    private static String upper(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
