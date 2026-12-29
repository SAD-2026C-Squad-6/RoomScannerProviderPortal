package shrinejar.roomscanner_bookingservice.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import shrinejar.roomscanner_bookingservice.inventory.dto.StayRequest;
import shrinejar.roomscanner_bookingservice.shared.DatabaseTest;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;
import tools.jackson.databind.json.JsonMapper;

/** The Discounts screen's requests, from the endpoint to the database and back. */
class DiscountDatabaseTest extends DatabaseTest {

    @Autowired
    private InventoryExternalApi inventoryExternalApi;

    @Autowired
    private JsonMapper jsonMapper;

    // Each test has its own provider, so the lists hold only its own packages and rooms
    private final UUID providerId = UUID.randomUUID();
    private final short shard = ShardRouter.getDestinationShard(providerId);

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("X-Provider-Id", providerId).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private UUID create(String name, int percent) throws Exception {
        String saved = send(post("/api/v1/discounts"), "{\"name\": \"" + name + "\", \"type\": \"PERCENT\", \"value\": " + percent + "}")
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(jsonMapper.readTree(saved).get("packageId").stringValue());
    }

    private ResultActions assign(UUID roomId, UUID packageId) throws Exception {
        return send(put("/api/v1/rooms/{roomId}/discount", roomId),
            "{\"packageId\": " + (packageId == null ? null : "\"" + packageId + "\"") + "}");
    }

    private long premiumPriceOfOneNight(UUID roomId) {
        LocalDate day = LocalDate.now().plusDays(5);
        return inventoryExternalApi.createQuote(shard, new StayRequest(providerId, roomId, day, day.plusDays(1), 1, 1, 0, true)).totalAmount();
    }

    @Test
    void aNewPackageHasEverythingTheScreenShows() throws Exception {
        send(post("/api/v1/discounts"), "{\"name\": \"  Winter Saver \", \"type\": \"PERCENT\", \"value\": 10}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.packageId").isNotEmpty())
            .andExpect(jsonPath("$.name").value("Winter Saver"))
            .andExpect(jsonPath("$.type").value("PERCENT"))
            .andExpect(jsonPath("$.value").value(10))
            .andExpect(jsonPath("$.currency").value(nullValue()))
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.eligibility").value("PREMIUM"))
            .andExpect(jsonPath("$.roomCount").value(0))
            .andExpect(jsonPath("$.version").value(1))
            .andExpect(jsonPath("$.createdAt").isNotEmpty())
            .andExpect(jsonPath("$.cancelledAt").value(nullValue()));
    }

    @Test
    void theListIsNewestFirstAndCountsTheRoomsOnEachPackage() throws Exception {
        UUID winter = create("Winter", 10);
        UUID summer = create("Summer", 20);
        assign(saveRoom(shard, providerId, 1, null), winter).andExpect(status().isOk());
        assign(saveRoom(shard, providerId, 1, null), winter).andExpect(status().isOk());

        send(get("/api/v1/discounts"), "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[*].packageId", contains(summer.toString(), winter.toString())))
            .andExpect(jsonPath("$.items[*].roomCount", contains(0, 2)))
            .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void aChangeRaisesTheVersionAndKeepsWhatWasNotSent() throws Exception {
        UUID packageId = create("Winter", 10);

        send(patch("/api/v1/discounts/{id}", packageId), "{\"version\": 1, \"value\": 25}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Winter"))
            .andExpect(jsonPath("$.value").value(25))
            .andExpect(jsonPath("$.version").value(2));
        send(patch("/api/v1/discounts/{id}", packageId), "{\"version\": 1, \"value\": 30}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
            .andExpect(jsonPath("$.current.value").value(25));
        send(patch("/api/v1/discounts/{id}", packageId), "{\"value\": 30}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.version.code").value("REQUIRED"));
    }

    @Test
    void aNameIsTakenWhileItsPackageRuns() throws Exception {
        UUID winter = create("Winter", 10);
        UUID summer = create("Summer", 10);

        send(post("/api/v1/discounts"), "{\"name\": \"WINTER\", \"type\": \"PERCENT\", \"value\": 5}")
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NAME_TAKEN"));
        send(patch("/api/v1/discounts/{id}", summer), "{\"version\": 1, \"name\": \"winter\"}")
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NAME_TAKEN"));
        send(patch("/api/v1/discounts/{id}", winter), "{\"version\": 1, \"name\": \"WINTER\"}").andExpect(status().isOk());

        send(post("/api/v1/discounts/{id}/cancel", winter), "").andExpect(status().isOk());
        create("Winter", 5);
    }

    @Test
    void aRoomGetsThePackagesPriceUntilThePackageIsCancelled() throws Exception {
        UUID packageId = create("Winter", 10);
        UUID roomId = saveRoom(shard, providerId, 1, null);
        assertThat(premiumPriceOfOneNight(roomId)).isEqualTo(10_005);

        assign(roomId, packageId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roomId").value(roomId.toString()))
            .andExpect(jsonPath("$.pricePerNight.amount").value(10005))
            .andExpect(jsonPath("$.packageId").value(packageId.toString()));
        assertThat(premiumPriceOfOneNight(roomId)).isEqualTo(9_004);   // 1000.5 cents off, rounded up

        send(post("/api/v1/discounts/{id}/cancel", packageId), "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.cancelledAt").isNotEmpty())
            .andExpect(jsonPath("$.roomCount").value(0));
        assertThat(premiumPriceOfOneNight(roomId)).isEqualTo(10_005);
        send(get("/api/v1/discounts/rooms"), "")
            .andExpect(jsonPath("$.items[0].roomId").value(roomId.toString()))
            .andExpect(jsonPath("$.items[0].packageId").value(nullValue()));

        // Cancelling again changes nothing
        send(post("/api/v1/discounts/{id}/cancel", packageId), "")
            .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void aPackageCanBeTakenOffARoom() throws Exception {
        UUID roomId = saveRoom(shard, providerId, 1, null);
        assign(roomId, create("Winter", 10));

        assign(roomId, null).andExpect(status().isOk()).andExpect(jsonPath("$.packageId").value(nullValue()));

        assertThat(premiumPriceOfOneNight(roomId)).isEqualTo(10_005);
    }

    @Test
    void theRoomListLeavesOutClosedRooms() throws Exception {
        UUID onSale = saveRoom(shard, providerId, 1, null);
        UUID closed = saveRoom(shard, providerId, 1, null);
        db(shard).sql("UPDATE room SET status = 'CLOSED' WHERE room_id = :roomId").param("roomId", closed).update();

        send(get("/api/v1/discounts/rooms"), "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[*].roomId", contains(onSale.toString())));
    }
}
