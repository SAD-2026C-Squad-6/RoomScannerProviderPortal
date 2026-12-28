package shrinejar.roomscanner_catalogueservice.ownsearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.partner.PartnerClient;
import shrinejar.roomscanner_catalogueservice.partner.PartnerUnavailableException;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * GET /api/v1/search on a real PostgreSQL and Redis, in the contract's shape. Only the talk with CP is played here;
 * RatingKafkaTest has it on a real Kafka. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "app.outbox.relay-enabled=false")
@AutoConfigureMockMvc
class OwnSearchApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final LocalDate CHECK_IN = LocalDate.now().plusDays(30);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient db;

    @Autowired
    private StringRedisTemplate redis;

    @MockitoSpyBean   // a spy, because the listener for CP's replies needs the real class
    private PartnerClient partnerClient;

    private final UUID providerId = UUID.randomUUID();

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @BeforeEach
    void cpAnswers() {
        doReturn(JSON.readTree("""
            {"providerId": "%s", "overall": {"average": 4.5, "count": 2}, "subcategories": null, "totalReviews": 2,
             "comments": [{"reviewId": "review-1842", "overallStars": 5, "comment": "Quiet room.", "createdAt": "2026-12-11T04:30:00Z"}],
             "commentsCursor": null}""".formatted(providerId))).when(partnerClient).ask(any(), any(), any());
        profile(providerId, "Rex");
    }

    private void profile(UUID provider, String name) {
        db.sql("""
            INSERT INTO provider_summary (provider_id, company_name, provider_type, logo_url, source_updated_at)
            VALUES (?, ?, 'MOTEL_HOSTEL', 'https://img.example/logo.png', now())
            """).params(provider, name).update();
    }

    private UUID room(UUID provider, String name, String type, String... amenities) {
        UUID branchId = UUID.randomUUID();
        UUID roomId = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, 'VN-HCM', 'Riverside', '1 Le Loi')")
            .params(branchId, provider).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)").params(roomId, branchId, provider).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, ?, ?, 2, 'ACTIVE')")
            .params(roomId, name, type).update();
        for (String amenity : amenities) {
            db.sql("INSERT INTO room_amenity (room_id, amenity_code) VALUES (?, ?)").params(roomId, amenity).update();
        }
        redis.opsForValue().set("price:v1:" + roomId, """
            {"pricePerNight": {"amount": 9000, "currency": "USD"}, "baseQuantity": 5, "discount": null, "asOf": "2026-12-24T09:00:00Z"}""");
        for (int night = 0; night < 3; night++) {
            LocalDate date = CHECK_IN.plusDays(night);
            redis.opsForHash().put("avail:v1:" + roomId + ":" + YearMonth.from(date), date.toString(), "2");
        }
        return roomId;
    }

    private MockHttpServletResponse call(String query) throws Exception {
        return mockMvc.perform(get("/api/v1/search" + query).header(ProviderIdHeader.NAME, providerId)).andReturn().getResponse();
    }

    private JsonNode search(String query) throws Exception {
        MockHttpServletResponse response = call(query);
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
        return JSON.readTree(response.getContentAsString());
    }

    @Test
    void answersInTheContractsShapeWithTheCallersRoomsOnly() throws Exception {
        UUID bunk = room(providerId, "Dorm", "BUNK", "FREE_WIFI");
        room(providerId, "Suite", "DOUBLE");
        UUID another = UUID.randomUUID();
        profile(another, "Another");
        room(another, "Their dorm", "BUNK", "FREE_WIFI");
        UUID branch = db.sql("SELECT branch_id FROM room_identity WHERE room_id = ?").param(bunk).query(UUID.class).single();

        JsonNode page = search("?cityId=VN-HCM&term=free wifi&providerType=Motel/Hostel&roomType=BUNK&amenities=FREE_WIFI&amenities=KITCHEN"
            + "&checkIn=" + CHECK_IN + "&checkOut=" + CHECK_IN.plusDays(3) + "&guests=2&limit=20");

        assertThat(page).isEqualTo(JSON.readTree("""
            {"providers": [{
               "providerId": "%s", "name": "Rex", "logoUrl": "https://img.example/logo.png", "type": "Motel/Hostel",
               "amenities": ["FREE_WIFI"], "roomTypes": ["BUNK"],
               "roomSummaries": [{"roomId": "%s", "name": "Dorm", "roomType": "BUNK", "branchId": "%s", "branchName": "Riverside",
                 "amenities": ["FREE_WIFI"], "quantityAvailable": 2, "pricePerNight": {"amount": 9000, "currency": "USD"}}],
               "rating": {"overall": {"average": 4.5, "count": 2},
                 "comments": [{"reviewId": "review-1842", "overallStars": 5, "comment": "Quiet room.", "createdAt": "2026-12-11T04:30:00Z"}]}}],
             "nextCursor": null}""".formatted(providerId, bunk, branch)));
        verify(partnerClient).ask(eq("rating.stats.get"), eq(providerId.toString()), any());
    }

    @Test
    void whenCpIsSilentTheRoomsStillShow() throws Exception {
        doThrow(new PartnerUnavailableException("CP did not answer")).when(partnerClient).ask(any(), any(), any());
        room(providerId, "Dorm", "BUNK");

        JsonNode provider = search("").get("providers").get(0);

        assertThat(provider.get("rating")).isEqualTo(JSON.readTree("{\"status\": \"UNAVAILABLE\"}"));
        assertThat(provider.get("roomSummaries").get(0).get("quantityAvailable").intValue()).isEqualTo(5);   // no dates: all of them
    }

    @Test
    void theNextPageStartsAfterTheLastRoom() throws Exception {
        room(providerId, "One", "BUNK");
        room(providerId, "Two", "BUNK");

        JsonNode first = search("?limit=1");
        JsonNode second = search("?limit=1&cursor=" + first.get("nextCursor").stringValue());

        assertThat(first.get("providers").get(0).get("roomSummaries")).hasSize(1);
        assertThat(second.get("providers").get(0).get("roomSummaries")).hasSize(1);
        assertThat(second.get("providers").get(0).get("roomSummaries")).isNotEqualTo(first.get("providers").get(0).get("roomSummaries"));
        assertThat(second.get("nextCursor").isNull()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({ "roomType=SUITE, roomType", "amenities=PRIVATE_BATHROOM, amenities", "checkIn=15/01/2027, checkIn", "guests=two, guests",
        "limit=0, limit", "cursor=x, cursor", "cityId=FR-PAR, cityId", "providerType=Castle, providerType" })
    void anInvalidFilterOrCursorIs400(String query, String field) throws Exception {
        MockHttpServletResponse response = call("?" + query);

        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode error = JSON.readTree(response.getContentAsString());
        assertThat(error.get("code").stringValue()).isEqualTo("INVALID_REQUEST");
        assertThat(error.get("details").get(0).get("field").stringValue()).isEqualTo(field);
        verify(partnerClient, never()).ask(any(), any(), any());
    }

    @Test
    void needsToKnowWhoIsAsking() throws Exception {
        assertThat(mockMvc.perform(get("/api/v1/search")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }
}
