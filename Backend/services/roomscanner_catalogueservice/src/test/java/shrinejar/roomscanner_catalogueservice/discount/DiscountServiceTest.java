package shrinejar.roomscanner_catalogueservice.discount;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageForm;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountPackageView;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountResult;
import shrinejar.roomscanner_catalogueservice.discount.dto.DiscountResultStatus;
import shrinejar.roomscanner_catalogueservice.shared.event.DiscountPackageCancelled;

class DiscountServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();

    private DiscountRepository discountRepository;
    private ApplicationEventPublisher eventPublisher;
    private DiscountService discountService;

    @BeforeEach
    void setUp() {
        discountRepository = mock(DiscountRepository.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        discountService = new DiscountService(discountRepository, eventPublisher);
        when(discountRepository.findByIdAndProvider(any(), eq(PROVIDER))).thenAnswer(inv ->
            Optional.of(new DiscountPackageView(inv.getArgument(0), "Premium", "PERCENT", BigDecimal.TEN, null, 1,
                "ACTIVE", null, OffsetDateTime.now())));
    }

    private static String code(DiscountResult result, String field) {
        return result.errors().get(field).code();
    }

    @Test
    void createsPercentAndFixedPackagesWithNormalizedFields() {
        assertThat(discountService.createPackage(PROVIDER, new DiscountPackageForm(" Summer ", "percent", new BigDecimal("12.5"), null)).status())
            .isEqualTo(DiscountResultStatus.SUCCESS);
        verify(discountRepository).insert(any(), eq(PROVIDER), eq("Summer"), eq("PERCENT"), eq(new BigDecimal("12.5")), eq(null));

        assertThat(discountService.createPackage(PROVIDER, new DiscountPackageForm("Flat", "FIXED", new BigDecimal("200000"), "vnd")).status())
            .isEqualTo(DiscountResultStatus.SUCCESS);
        verify(discountRepository).insert(any(), eq(PROVIDER), eq("Flat"), eq("FIXED"), eq(new BigDecimal("200000")), eq("VND"));
    }

    @Test
    void enforcesTheValueRules() {
        assertThat(code(discountService.createPackage(PROVIDER, new DiscountPackageForm("A", "PERCENT", new BigDecimal("101"), null)), "value")).isEqualTo("OUT_OF_RANGE");
        assertThat(code(discountService.createPackage(PROVIDER, new DiscountPackageForm("A", "PERCENT", BigDecimal.ZERO, null)), "value")).isEqualTo("OUT_OF_RANGE");
        assertThat(code(discountService.createPackage(PROVIDER, new DiscountPackageForm("A", "PERCENT", new BigDecimal("10.555"), null)), "value")).isEqualTo("TOO_PRECISE");
        assertThat(code(discountService.createPackage(PROVIDER, new DiscountPackageForm("A", "PERCENT", BigDecimal.TEN, "VND")), "currency")).isEqualTo("NOT_ALLOWED");
        assertThat(code(discountService.createPackage(PROVIDER, new DiscountPackageForm("A", "FIXED", new BigDecimal("10.5"), "AUD")), "value")).isEqualTo("NOT_WHOLE");
        assertThat(code(discountService.createPackage(PROVIDER, new DiscountPackageForm("A", "FIXED", BigDecimal.TEN, null)), "currency")).isEqualTo("REQUIRED");
        assertThat(code(discountService.createPackage(PROVIDER, new DiscountPackageForm("A", "BOGO", BigDecimal.TEN, null)), "type")).isEqualTo("INVALID");
        assertThat(discountService.createPackage(PROVIDER, new DiscountPackageForm(null, null, null, null)).errors())
            .containsOnlyKeys("name", "type", "value");
        verify(discountRepository, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void firstCancelAnnouncesItAndASecondCancelChangesNothing() {
        UUID packageId = UUID.randomUUID();
        when(discountRepository.cancel(packageId, PROVIDER)).thenReturn(true, false);

        assertThat(discountService.cancelPackage(PROVIDER, packageId).status()).isEqualTo(DiscountResultStatus.SUCCESS);
        assertThat(discountService.cancelPackage(PROVIDER, packageId).status()).isEqualTo(DiscountResultStatus.SUCCESS);

        verify(eventPublisher).publishEvent(new DiscountPackageCancelled(packageId, PROVIDER));   // exactly once
    }

    @Test
    void anotherProvidersPackageLooksMissing() {
        UUID other = UUID.randomUUID();
        when(discountRepository.findByIdAndProvider(any(), eq(other))).thenReturn(Optional.empty());

        assertThat(discountService.cancelPackage(other, UUID.randomUUID()).status()).isEqualTo(DiscountResultStatus.NOT_FOUND);
        verify(discountRepository, never()).cancel(any(), any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }
}
