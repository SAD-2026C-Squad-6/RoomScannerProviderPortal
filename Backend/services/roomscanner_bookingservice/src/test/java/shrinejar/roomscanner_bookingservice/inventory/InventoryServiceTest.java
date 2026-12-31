package shrinejar.roomscanner_bookingservice.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;

import shrinejar.roomscanner_bookingservice.inventory.dto.QuantityRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.DiscountPackageModel;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.partner.PartnerError;
import shrinejar.roomscanner_bookingservice.partner.PartnerException;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.FieldErrorsException;
import shrinejar.roomscanner_bookingservice.shared.RefusalException;
import shrinejar.roomscanner_bookingservice.shared.enums.RoomStatus;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    private static final short SHARD = 0;
    private static final UUID PROVIDER_ID = UUID.fromString("9daf4ec4-f022-5c60-857c-7075316d9512");   // on shard 0
    private static final UUID ROOM_ID = UUID.randomUUID();
    private static final UUID PACKAGE_ID = UUID.randomUUID();

    // Already 11 January in Sydney
    private static final Instant NOW = Instant.parse("2027-01-10T14:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 11);

    @Mock
    private RoomExternalApi roomExternalApi;

    @Mock
    private NightRepository nightRepository;

    @Mock
    private QuoteRepository quoteRepository;

    @Mock
    private DiscountRepository discountRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    private InventoryService inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(roomExternalApi, nightRepository, quoteRepository, discountRepository,
            Clock.fixed(NOW, ZoneOffset.UTC), Map.of(SHARD, transactionManager));
        lenient().when(roomExternalApi.find(SHARD, PROVIDER_ID, ROOM_ID)).thenReturn(Optional.of(room(RoomStatus.ON_SALE)));
        lenient().when(roomExternalApi.lock(SHARD, PROVIDER_ID, ROOM_ID)).thenReturn(Optional.of(room(RoomStatus.ON_SALE)));
    }

    private static RoomModel room(RoomStatus status) {
        return new RoomModel(ROOM_ID, PROVIDER_ID, UUID.randomUUID(), "Australia/Sydney", 10_005, "USD", 3, PACKAGE_ID, status);
    }

    private static StayRequest stay(LocalDate checkIn, LocalDate checkOut, int rooms, int adults, int children, boolean premium) {
        return new StayRequest(PROVIDER_ID, ROOM_ID, checkIn, checkOut, rooms, adults, children, premium);
    }

    private static DiscountPackageModel winterSaver() {
        return new DiscountPackageModel(PACKAGE_ID, PROVIDER_ID, "Winter Saver", 10, 1, OffsetDateTime.now(), null);
    }

    private String refusalOf(StayRequest stay) {
        PartnerException[] refusal = new PartnerException[1];
        assertThatExceptionOfType(PartnerException.class)
            .isThrownBy(() -> inventoryService.createQuote(SHARD, stay)).satisfies(ex -> refusal[0] = ex);
        verify(quoteRepository, never()).insert(anyShort(), any());
        PartnerError error = refusal[0].error();
        return error.details().isEmpty() ? error.code() : error.code() + " " + error.details().getFirst().field();
    }

    @Test
    void aPremiumGuestGetsTheRoomsPackageAndAPriceThatHoldsFor15Minutes() {
        when(discountRepository.findRunning(SHARD, PROVIDER_ID, PACKAGE_ID)).thenReturn(Optional.of(winterSaver()));

        QuoteModel quote = inventoryService.createQuote(SHARD, stay(TODAY, TODAY.plusDays(3), 2, 2, 1, true));

        assertThat(quote.nightlyRate()).isEqualTo(10_005);
        assertThat(quote.discountAmount()).isEqualTo(6_003);    // 10% of 3 nights x 2 rooms x 100.05
        assertThat(quote.totalAmount()).isEqualTo(54_027);
        assertThat(quote.currency()).isEqualTo("USD");
        assertThat(quote.packageName()).isEqualTo("Winter Saver");
        assertThat(quote.expiresAt().toInstant()).isEqualTo(NOW.plusSeconds(15 * 60));
        verify(quoteRepository).insert(SHARD, quote);
    }

    @Test
    void aGuestWithoutPremiumPaysTheFullPrice() {
        QuoteModel quote = inventoryService.createQuote(SHARD, stay(TODAY, TODAY.plusDays(1), 1, 1, 0, false));

        assertThat(quote.discountAmount()).isZero();
        assertThat(quote.totalAmount()).isEqualTo(10_005);
        assertThat(quote.packageId()).isNull();
        assertThat(quote.packageName()).isNull();
    }

    @Test
    void aPackageThatIsCancelledOrNotTheProvidersGivesNoDiscount() {
        when(discountRepository.findRunning(SHARD, PROVIDER_ID, PACKAGE_ID)).thenReturn(Optional.empty());

        assertThat(inventoryService.createQuote(SHARD, stay(TODAY, TODAY.plusDays(1), 1, 1, 0, true)).totalAmount())
            .isEqualTo(10_005);
    }

    @ParameterizedTest
    @CsvSource({
        "-1, 1, 1, 1, 0, checkIn",      // yesterday in Sydney, though still today in UTC
        "2, 2, 1, 1, 0, checkOut",
        "2, 1, 1, 1, 0, checkOut",
        "0, 1, 0, 1, 0, roomQuantity",
        "0, 1, 3, 1, 1, roomQuantity",  // more rooms than people
        "0, 1, 1, 0, 1, adults",
        "0, 1, 1, 1, -1, children"})
    void anImpossibleStayIsRefusedWithTheField(int checkIn, int checkOut, int rooms, int adults, int children, String field) {
        assertThat(refusalOf(stay(TODAY.plusDays(checkIn), TODAY.plusDays(checkOut), rooms, adults, children, false)))
            .isEqualTo("INVALID_REQUEST " + field);
    }

    @Test
    void aStayThatDoesNotFitOnItsBusiestNightIsSoldOut() {
        when(nightRepository.findMostHeld(SHARD, ROOM_ID, TODAY, TODAY.plusDays(2))).thenReturn(2);

        assertThat(refusalOf(stay(TODAY, TODAY.plusDays(2), 2, 2, 0, false))).isEqualTo("SOLD_OUT");
    }

    @Test
    void aRoomThatIsClosedOrAnotherProvidersIsNotFound() {
        when(roomExternalApi.find(SHARD, PROVIDER_ID, ROOM_ID))
            .thenReturn(Optional.of(room(RoomStatus.CLOSED)), Optional.empty());
        StayRequest stay = stay(TODAY, TODAY.plusDays(1), 1, 1, 0, false);

        assertThat(refusalOf(stay)).isEqualTo("NOT_FOUND");
        assertThat(refusalOf(stay)).isEqualTo("NOT_FOUND");
    }

    @Test
    void holdsRoomsOnlyWhenEnoughAreFreeEveryNight() {
        when(nightRepository.findMostHeld(SHARD, ROOM_ID, TODAY, TODAY.plusDays(2))).thenReturn(1);

        assertThat(inventoryService.hold(SHARD, room(RoomStatus.ON_SALE), TODAY, TODAY.plusDays(2), 3)).isFalse();
        verify(nightRepository, never()).hold(anyShort(), any(), any(), any(), anyInt());

        assertThat(inventoryService.hold(SHARD, room(RoomStatus.ON_SALE), TODAY, TODAY.plusDays(2), 2)).isTrue();
        verify(nightRepository).hold(SHARD, ROOM_ID, TODAY, TODAY.plusDays(2), 2);
    }

    @Test
    void theQuantityMayGoDownToTheRoomsAlreadyHeldButNotBelow() {
        when(nightRepository.findMostHeldFrom(SHARD, ROOM_ID, TODAY)).thenReturn(2);

        assertThat(inventoryService.changeQuantity(PROVIDER_ID, ROOM_ID, new QuantityRequest(2)).baseQuantity()).isEqualTo(2);
        verify(roomExternalApi).setQuantity(SHARD, ROOM_ID, 2);

        assertThatExceptionOfType(RefusalException.class)
            .isThrownBy(() -> inventoryService.changeQuantity(PROVIDER_ID, ROOM_ID, new QuantityRequest(1)))
            .satisfies(ex -> {
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.getCode()).isEqualTo("QUANTITY_BELOW_HELD");
            });
        verify(roomExternalApi, never()).setQuantity(SHARD, ROOM_ID, 1);
    }

    @ParameterizedTest
    @CsvSource(value = {"null", "0", "1001"}, nullValues = "null")
    void aQuantityOutsideTheLimitsIsRefused(Integer quantity) {
        assertThatExceptionOfType(FieldErrorsException.class)
            .isThrownBy(() -> inventoryService.changeQuantity(PROVIDER_ID, ROOM_ID, new QuantityRequest(quantity)))
            .satisfies(ex -> assertThat(ex.getErrors().getFirst().field()).isEqualTo("baseQuantity"));
    }

    @Test
    void theQuantityOfAClosedRoomCannotChange() {
        when(roomExternalApi.lock(SHARD, PROVIDER_ID, ROOM_ID)).thenReturn(Optional.of(room(RoomStatus.CLOSED)));

        assertThatExceptionOfType(RefusalException.class)
            .isThrownBy(() -> inventoryService.changeQuantity(PROVIDER_ID, ROOM_ID, new QuantityRequest(5)))
            .satisfies(ex -> assertThat(ex.getCode()).isEqualTo("ROOM_CLOSED"));
    }
}
