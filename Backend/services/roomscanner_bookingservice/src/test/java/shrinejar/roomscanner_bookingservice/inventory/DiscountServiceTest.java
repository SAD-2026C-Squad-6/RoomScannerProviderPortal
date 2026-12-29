package shrinejar.roomscanner_bookingservice.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.PlatformTransactionManager;

import shrinejar.roomscanner_bookingservice.inventory.dto.AssignPackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.CreatePackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.UpdatePackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.DiscountPackageModel;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.shared.FieldErrorsException;
import shrinejar.roomscanner_bookingservice.shared.RefusalException;
import shrinejar.roomscanner_bookingservice.shared.dto.FieldError;

@ExtendWith(MockitoExtension.class)
class DiscountServiceTest {

    private static final short SHARD = 0;
    private static final UUID PROVIDER_ID = UUID.fromString("9daf4ec4-f022-5c60-857c-7075316d9512");   // on shard 0
    private static final UUID PACKAGE_ID = UUID.randomUUID();
    private static final UUID ROOM_ID = UUID.randomUUID();

    @Mock
    private DiscountRepository discountRepository;

    @Mock
    private RoomExternalApi roomExternalApi;

    @Mock
    private PlatformTransactionManager transactionManager;

    private DiscountService discountService;

    @BeforeEach
    void setUp() {
        discountService = new DiscountService(discountRepository, roomExternalApi, Map.of(SHARD, transactionManager));
    }

    private static DiscountPackageModel savedPackage(int version, OffsetDateTime cancelledAt) {
        return new DiscountPackageModel(PACKAGE_ID, PROVIDER_ID, "Winter Saver", 10, version, OffsetDateTime.now(), cancelledAt);
    }

    private static void assertRefused(Runnable request, String code) {
        assertThatExceptionOfType(RefusalException.class).isThrownBy(request::run)
            .satisfies(ex -> assertThat(ex.getCode()).isEqualTo(code));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "null, PERCENT, 10, name",
        "'  ', PERCENT, 10, name",
        "A name that is much longer than the sixty characters a package can have, PERCENT, 10, name",
        "Winter, FIXED, 10, type",
        "Winter, null, 10, type",
        "Winter, PERCENT, null, value",
        "Winter, PERCENT, 0, value",
        "Winter, PERCENT, 51, value"})
    void aPackageWithAWrongFieldIsRefused(String name, String type, Integer value, String field) {
        assertThatExceptionOfType(FieldErrorsException.class)
            .isThrownBy(() -> discountService.create(PROVIDER_ID, new CreatePackageRequest(name, type, value)))
            .satisfies(ex -> assertThat(ex.getErrors()).extracting(FieldError::field).containsExactly(field));
        verify(discountRepository, never()).insert(anyShort(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void aNameARunningPackageHasIsTaken() {
        doThrow(new DuplicateKeyException("ux_discount_package_running_name")).when(discountRepository)
            .insert(anyShort(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());

        assertRefused(() -> discountService.create(PROVIDER_ID, new CreatePackageRequest("Winter Saver", "PERCENT", 10)), "NAME_TAKEN");
    }

    @Test
    void aChangeMadeOnAnOldVersionIsRefusedWithTheCurrentPackage() {
        when(discountRepository.findForUpdate(SHARD, PROVIDER_ID, PACKAGE_ID)).thenReturn(Optional.of(savedPackage(3, null)));
        when(roomExternalApi.findOnSale(SHARD, PROVIDER_ID)).thenReturn(List.of());

        assertThatExceptionOfType(RefusalException.class)
            .isThrownBy(() -> discountService.update(PROVIDER_ID, PACKAGE_ID, new UpdatePackageRequest(2, "Summer", 20)))
            .satisfies(ex -> {
                assertThat(ex.getCode()).isEqualTo("VERSION_CONFLICT");
                assertThat(ex.getCurrent()).hasFieldOrPropertyWithValue("version", 3).hasFieldOrPropertyWithValue("name", "Winter Saver");
            });
    }

    @Test
    void aCancelledPackageCannotBeChangedOrPutOnARoom() {
        when(discountRepository.findForUpdate(SHARD, PROVIDER_ID, PACKAGE_ID))
            .thenReturn(Optional.of(savedPackage(2, OffsetDateTime.now())));

        assertRefused(() -> discountService.update(PROVIDER_ID, PACKAGE_ID, new UpdatePackageRequest(2, "Summer", 20)), "PACKAGE_CANCELLED");
        assertRefused(() -> discountService.assign(PROVIDER_ID, ROOM_ID, new AssignPackageRequest(PACKAGE_ID)), "PACKAGE_CANCELLED");
        verify(roomExternalApi, never()).setPackage(anyShort(), any(), any());
    }

    @Test
    void aPackageOrRoomOfAnotherProviderIsNotFound() {
        when(discountRepository.findForUpdate(SHARD, PROVIDER_ID, PACKAGE_ID)).thenReturn(Optional.empty());
        when(roomExternalApi.lock(SHARD, PROVIDER_ID, ROOM_ID)).thenReturn(Optional.empty());

        assertRefused(() -> discountService.cancel(PROVIDER_ID, PACKAGE_ID), "NOT_FOUND");
        assertRefused(() -> discountService.assign(PROVIDER_ID, ROOM_ID, new AssignPackageRequest(PACKAGE_ID)), "NOT_FOUND");
        assertRefused(() -> discountService.assign(PROVIDER_ID, ROOM_ID, new AssignPackageRequest(null)), "NOT_FOUND");
    }
}
