package shrinejar.roomscanner_bookingservice.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;

/** The nightly counts, quotes and quantity in a real database, two guests at once included. */
class InventoryDatabaseTest extends DatabaseTest {

    private static final short SHARD = 1;
    private static final LocalDate DAY_1 = LocalDate.now().plusDays(10);

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    @Autowired
    private RoomExternalApi roomExternalApi;

    @Autowired
    private NightRepository nightRepository;

    private boolean hold(UUID roomId, LocalDate checkIn, LocalDate checkOut, int quantity) {
        return transaction(SHARD).execute(status -> inventoryExternalApi.hold(SHARD,
            roomExternalApi.lock(SHARD, PROVIDER_ON_SHARD_1, roomId).orElseThrow(), checkIn, checkOut, quantity));
    }

    private ResultActions changeQuantity(UUID providerId, UUID roomId, String body) throws Exception {
        return mvc.perform(patch("/api/v1/rooms/{roomId}/sellable", roomId).header("X-Provider-Id", providerId)
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void countsPerNightAndTheMorningOfCheckOutIsFree() {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_1, 3, null);

        assertThat(hold(roomId, DAY_1, DAY_1.plusDays(2), 2)).isTrue();
        assertThat(hold(roomId, DAY_1.plusDays(1), DAY_1.plusDays(3), 1)).isTrue();

        assertThat(nightRepository.findMostHeld(SHARD, roomId, DAY_1, DAY_1.plusDays(1))).isEqualTo(2);
        assertThat(nightRepository.findMostHeld(SHARD, roomId, DAY_1, DAY_1.plusDays(3))).isEqualTo(3);
        assertThat(nightRepository.findMostHeld(SHARD, roomId, DAY_1.plusDays(2), DAY_1.plusDays(3))).isEqualTo(1);
        assertThat(nightRepository.findMostHeld(SHARD, roomId, DAY_1.plusDays(3), DAY_1.plusDays(9))).isZero();
        assertThat(nightRepository.findMostHeldFrom(SHARD, roomId, DAY_1.plusDays(2))).isEqualTo(1);
    }

    @Test
    void releasingAStayFreesItsRoomsAgain() {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_1, 1, null);
        hold(roomId, DAY_1, DAY_1.plusDays(2), 1);
        assertThat(hold(roomId, DAY_1.plusDays(1), DAY_1.plusDays(2), 1)).isFalse();

        inventoryExternalApi.release(SHARD, roomId, DAY_1, DAY_1.plusDays(2), 1);

        assertThat(hold(roomId, DAY_1.plusDays(1), DAY_1.plusDays(2), 1)).isTrue();
        // More than was held can never be given back
        assertThatThrownBy(() -> inventoryExternalApi.release(SHARD, roomId, DAY_1, DAY_1.plusDays(2), 1))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void onlyOneOfTwoGuestsAtTheSameTimeGetsTheLastRoom() throws Exception {
        try (ExecutorService guests = Executors.newFixedThreadPool(8)) {
            for (int round = 0; round < 10; round++) {
                UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_1, 1, null);
                Callable<Boolean> guest = () -> hold(roomId, DAY_1, DAY_1.plusDays(2), 1);

                long held = guests.invokeAll(List.of(guest, guest, guest, guest)).stream().filter(future -> future.resultNow()).count();

                assertThat(held).isEqualTo(1);
            }
        }
    }

    @Test
    void aQuoteIsSavedAndOnlyItsOwnProviderFindsIt() {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_1, 2, null);

        QuoteModel quote = inventoryExternalApi.createQuote(SHARD,
            new StayRequest(PROVIDER_ON_SHARD_1, roomId, DAY_1, DAY_1.plusDays(2), 1, 2, 1, true));

        QuoteModel found = inventoryExternalApi.findQuote(SHARD, PROVIDER_ON_SHARD_1, quote.quoteId()).orElseThrow();
        assertThat(found).usingRecursiveComparison().ignoringFields("expiresAt").isEqualTo(quote);
        assertThat(found.expiresAt().toInstant()).isCloseTo(quote.expiresAt().toInstant(),
            org.assertj.core.api.Assertions.within(1, java.time.temporal.ChronoUnit.MILLIS));
        assertThat(inventoryExternalApi.findQuote(SHARD, UUID.randomUUID(), quote.quoteId())).isEmpty();
        // A quote holds no rooms
        assertThat(nightRepository.findMostHeld(SHARD, roomId, DAY_1, DAY_1.plusDays(2))).isZero();
    }

    @Test
    void theProviderChangesTheQuantity() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_1, 3, null);
        hold(roomId, DAY_1, DAY_1.plusDays(1), 2);

        changeQuantity(PROVIDER_ON_SHARD_1, roomId, "{\"baseQuantity\": 2}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roomId").value(roomId.toString()))
            .andExpect(jsonPath("$.pricePerNight.amount").value(10005))
            .andExpect(jsonPath("$.pricePerNight.currency").value("USD"))
            .andExpect(jsonPath("$.baseQuantity").value(2));
        assertThat(roomExternalApi.find(SHARD, PROVIDER_ON_SHARD_1, roomId).orElseThrow().baseQuantity()).isEqualTo(2);

        changeQuantity(PROVIDER_ON_SHARD_1, roomId, "{\"baseQuantity\": 1}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("QUANTITY_BELOW_HELD"));
        assertThat(roomExternalApi.find(SHARD, PROVIDER_ON_SHARD_1, roomId).orElseThrow().baseQuantity()).isEqualTo(2);
    }

    @Test
    void everyRefusalHasACodeTheScreenCanRead() throws Exception {
        UUID roomId = saveRoom(SHARD, PROVIDER_ON_SHARD_1, 3, null);

        changeQuantity(UUID.randomUUID(), roomId, "{\"baseQuantity\": 2}")   // another provider's room
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        changeQuantity(PROVIDER_ON_SHARD_1, roomId, "{\"baseQuantity\": 0}")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.errors.baseQuantity.code").value("OUT_OF_RANGE"));
        changeQuantity(PROVIDER_ON_SHARD_1, roomId, "{\"baseQuantity\": 2.7}")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(patch("/api/v1/rooms/not-an-id/sellable").header("X-Provider-Id", PROVIDER_ON_SHARD_1)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
}
