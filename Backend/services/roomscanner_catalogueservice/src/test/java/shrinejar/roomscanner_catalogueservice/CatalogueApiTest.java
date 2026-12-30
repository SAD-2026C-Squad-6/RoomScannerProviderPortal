package shrinejar.roomscanner_catalogueservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.image.MemoryImageStorage;
import shrinejar.roomscanner_catalogueservice.image.TestImages;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The provider's whole journey over HTTP, as the API contract describes it, on a real PostgreSQL. The dev profile
 * plays Booking and payment's replies. Skipped when Docker is not running, so start Docker before pushing.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = { "app.outbox.relay-enabled=false", "spring.kafka.listener.auto-startup=false",
    "spring.profiles.active=dev" })
@AutoConfigureMockMvc
@Import(MemoryImageStorage.class)
class CatalogueApiTest {

    private static final byte[] PNG = TestImages.png(500, 250);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcClient db;

    @Autowired
    private MemoryImageStorage imageStorage;

    private final UUID provider = UUID.randomUUID();   // a new one per test, so tests do not see each other's rows

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
    }

    @Test
    void aRoomGoesFromDraftToArchived() throws Exception {
        db.sql("INSERT INTO provider_summary VALUES (?, 'Hung Stays', 'MOTEL_HOSTEL', NULL, now())").param(provider).update();
        String branch = createBranch("Saigon Central");
        JsonNode room = createRoom(branch, "Deluxe");
        String path = "/rooms/" + id(room);
        assertThat(room.get("status").asString()).isEqualTo("DRAFT");
        assertThat(room.get("providerCategory").asString()).isEqualTo("Motel/Hostel");
        assertThat(room.get("createdAt").asString()).endsWith("Z");

        bookingReplies(id(room), "sellable");
        JsonNode detail = read(200, get(url(path)));
        assertThat(detail.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(detail.get("sellable").isNull()).isTrue();
        assertThat(detail.get("sellableStatus").asString()).isEqualTo("UNAVAILABLE");

        JsonNode edited = read(200, json(patch(url(path)), "{\"version\": 2, \"name\": \"Suite\", \"amenities\": [\"KITCHEN\"]}"));
        assertThat(edited.get("version").asInt()).isEqualTo(3);
        assertThat(edited.get("amenities").toString()).isEqualTo("[\"KITCHEN\"]");
        JsonNode stale = read(409, json(patch(url(path)), "{\"version\": 2, \"name\": \"Old tab\"}"));
        assertThat(stale.get("code").asString()).isEqualTo("VERSION_CONFLICT");
        assertThat(stale.get("details").get(0).get("field").asString()).isEqualTo("version");
        assertThat(stale.get("current").get("name").asString()).isEqualTo("Suite");

        assertThat(read(202, post(url(path + "/archive"))).get("status").asString()).isEqualTo("ARCHIVE_PENDING");
        assertThat(read(202, post(url(path + "/archive"))).get("version").asInt()).isEqualTo(4);
        bookingReplies(id(room), "closed");

        assertThat(read(200, post(url(path + "/archive"))).has("archivedAt")).isTrue();
        read(404, get(url(path)));
        assertThat(read(200, get(url("/rooms"))).get("items")).isEmpty();
        assertThat(read(200, get(url("/archived-rooms/" + id(room)))).get("amenities").toString()).isEqualTo("[\"KITCHEN\"]");
        assertThat(names("/archived-rooms?limit=1")).containsExactly("Suite");
    }

    @Test
    void imagesCarryTheRoomsVersion() throws Exception {
        String room = id(createRoom(createBranch("Saigon Central"), "Deluxe"));
        bookingReplies(room, "sellable");
        String images = "/rooms/" + room + "/images";

        read(400, multipart(url(images)));
        read(201, multipart(url(images)).file("file", PNG));
        JsonNode two = read(201, multipart(url(images)).file("file", PNG));
        assertThat(two.get("version").asInt()).isEqualTo(4);
        assertThat(two.get("images").get(0).get("position").asInt()).isZero();
        String first = two.get("images").get(0).get("imageId").asString();
        String second = two.get("images").get(1).get("imageId").asString();

        String swapped = "{\"imageIds\": [\"" + second + "\", \"" + first + "\"], \"version\": %d}";
        read(409, json(put(url(images + "/order")), swapped.formatted(3)));
        JsonNode reordered = read(200, json(put(url(images + "/order")), swapped.formatted(4)));
        assertThat(reordered.get("images").get(0).get("imageId").asString()).isEqualTo(second);
        assertThat(reordered.get("version").asInt()).isEqualTo(5);

        JsonNode left = read(200, delete(url(images + "/" + second)));
        assertThat(left.get("images")).hasSize(1);
        JsonNode shown = read(200, get(url("/rooms/" + room)));
        assertThat(shown.get("images")).isEqualTo(left.get("images"));
        assertThat(shown.get("version")).isEqualTo(left.get("version"));
        assertThat(widthOf(shown.get("images").get(0), "fullUrl")).isEqualTo(500);
        assertThat(widthOf(shown.get("images").get(0), "thumbnailUrl")).isEqualTo(400);
    }

    @Test
    void listsArePagedInOrderWithoutGapsOrRepeats() throws Exception {
        List<String> branches = new ArrayList<>();
        for (String name : List.of("A", "B", "C")) {
            branches.add(createBranch(name));
        }
        for (String name : List.of("3", "1", "2", "5", "4")) {
            bookingReplies(id(createRoom(branches.get(0), name)), "sellable");
        }
        createRoom(branches.get(1), "elsewhere");

        assertThat(allPages("/branches?limit=2")).containsExactly("A", "B", "C");
        assertThat(allPages("/rooms?limit=2&branchId=" + branches.get(0))).containsExactly("3", "1", "2", "5", "4");
        assertThat(allPages("/rooms?limit=5&status=ACTIVE")).containsExactly("3", "1", "2", "5", "4");
        assertThat(names("/rooms?status=DRAFT")).containsExactly("elsewhere");

        // Rooms archived at the same moment still get a fixed order
        db.sql("""
            WITH gone AS (DELETE FROM room_listing USING room_identity ri
                          WHERE ri.room_id = room_listing.room_id AND ri.provider_id = ?
                          RETURNING room_listing.room_id, name, room_type, capacity)
            INSERT INTO archived_room_listing (room_id, name, room_type, capacity, archived_at)
            SELECT room_id, name, room_type, capacity, '2026-12-11T03:15:00Z' FROM gone""").param(provider).update();
        assertThat(allPages("/archived-rooms?limit=4")).containsExactlyInAnyOrder("1", "2", "3", "4", "5", "elsewhere");
    }

    @Test
    void anotherProviderSeesNothing() throws Exception {
        String branch = createBranch("Mine");
        String room = id(createRoom(branch, "Mine"));
        UUID stranger = UUID.randomUUID();

        for (String path : List.of("/branches", "/rooms", "/rooms?branchId=" + branch, "/archived-rooms")) {
            MockHttpServletResponse response = mockMvc.perform(get(url(path)).header(ProviderIdHeader.NAME, stranger)).andReturn().getResponse();
            assertThat(response.getContentAsString()).isEqualTo("{\"items\":[],\"nextCursor\":null}");
        }
        for (String path : List.of("/branches/" + branch, "/rooms/" + room, "/archived-rooms/" + room)) {
            assertThat(mockMvc.perform(get(url(path)).header(ProviderIdHeader.NAME, stranger)).andReturn().getResponse().getStatus())
                .isEqualTo(404);
        }
    }

    @Test
    void referenceDataHasEveryChoiceOfTheForms() throws Exception {
        JsonNode data = read(200, get(url("/reference-data")));

        assertThat(data.get("providerCategories").toString()).isEqualTo("[\"Resort\",\"Hotel\",\"Motel/Hostel\",\"Homestay\"]");
        assertThat(data.get("roomTypes").toString()).isEqualTo("[\"BUNK\",\"SINGLE_TWIN\",\"DOUBLE\"]");
        assertThat(data.get("amenities").get(0).toString()).isEqualTo("{\"code\":\"FREE_WIFI\",\"label\":\"Free Wi-Fi\"}");
        assertThat(data.get("amenities").valueStream().map(amenity -> amenity.get("code").asString()))
            .containsExactly("FREE_WIFI", "KITCHEN", "WASHING_MACHINE", "PETS_ALLOWED");
        assertThat(data.get("cities")).hasSize(20);
        assertThat(data.get("cities").get(0).propertyNames()).containsExactlyInAnyOrder("cityId", "name", "countryCode", "timeZone");
    }

    // ---------- Helpers ----------

    private int widthOf(JsonNode image, String size) {
        return TestImages.read(imageStorage.fileAt(image.get(size).asString())).getWidth();
    }

    private static String url(String path) {
        return ApiPaths.CATALOGUE + path;
    }

    private static String id(JsonNode room) {
        return room.get("roomId").asString();
    }

    private static AbstractMockHttpServletRequestBuilder<?> json(AbstractMockHttpServletRequestBuilder<?> request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletResponse call(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mockMvc.perform(request.header(ProviderIdHeader.NAME, provider)).andReturn().getResponse();
    }

    private JsonNode read(int expectedStatus, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        MockHttpServletResponse response = call(request);
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(expectedStatus);
        return jsonMapper.readTree(response.getContentAsString());
    }

    private String createBranch(String name) throws Exception {
        return read(201, json(post(url("/branches")), "{\"name\": \"" + name + "\", \"address\": \"1 Le Loi\", \"cityId\": \"VN-HCM\"}"))
            .get("branchId").asString();
    }

    private JsonNode createRoom(String branchId, String name) throws Exception {
        return read(201, json(post(url("/branches/" + branchId + "/rooms")), """
            {"name": "%s", "roomType": "DOUBLE", "capacity": 2, "amenities": ["FREE_WIFI"],
             "sellable": {"nightlyRate": {"amount": 5000, "currency": "USD"}, "baseQuantity": 3}}""".formatted(name)));
    }

    private void bookingReplies(String roomId, String reply) throws Exception {
        read(200, post("/dev/booking-replies/rooms/" + roomId + "/" + reply));
    }

    private List<String> names(String path) throws Exception {
        return read(200, get(url(path))).get("items").valueStream().map(item -> item.get("name").asString()).toList();
    }

    private List<String> allPages(String path) throws Exception {
        List<String> names = new ArrayList<>();
        String next = "";
        do {
            JsonNode page = read(200, get(url(path + next)));
            page.get("items").forEach(item -> names.add(item.get("name").asString()));
            next = page.get("nextCursor").isNull() ? null : "&cursor=" + page.get("nextCursor").asString();
        } while (next != null);
        return names;
    }
}
