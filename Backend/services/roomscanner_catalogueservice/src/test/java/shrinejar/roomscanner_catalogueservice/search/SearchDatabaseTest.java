package shrinejar.roomscanner_catalogueservice.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/** Whole searches on a real PostgreSQL: cleaning text, search terms, narrowing and scoring. Skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = { "app.outbox.relay-enabled=false", "spring.kafka.listener.auto-startup=false" })
class SearchDatabaseTest {

    private static final String SAIGON = "VN-HCM";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private SearchExternalApi engine;

    @Autowired
    private SearchTermRepository searchTermRepository;

    @Autowired
    private JdbcClient db;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
    }

    @BeforeEach
    void emptyCatalogue() {
        db.sql("TRUNCATE provider_summary, branch, room_identity, room_listing, room_amenity CASCADE").update();
    }

    private UUID provider(String name, ProviderType type) {
        UUID providerId = UUID.randomUUID();
        db.sql("""
            INSERT INTO provider_summary (provider_id, company_name, provider_type, source_updated_at)
            VALUES (?, ?, ?, now())
            """).params(providerId, name, type.name()).update();
        return providerId;
    }

    private UUID room(UUID providerId, String cityId, String status, RoomType type, Amenity... amenities) {
        UUID branchId = UUID.randomUUID();
        UUID roomId = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, ?, 'B', 'A')")
            .params(branchId, providerId, cityId).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)")
            .params(roomId, branchId, providerId).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, 'R', ?, 2, ?)")
            .params(roomId, type.name(), status).update();
        Arrays.stream(amenities).forEach(amenity -> db.sql("INSERT INTO room_amenity (room_id, amenity_code) VALUES (?, ?)")
            .params(roomId, amenity.name()).update());
        return roomId;
    }

    private UUID room(UUID providerId, RoomType type, Amenity... amenities) {
        return room(providerId, SAIGON, "ACTIVE", type, amenities);
    }

    private List<RoomMatch> search(String keyword) {
        return engine.search(new SearchQuery(SAIGON, null, keyword, Set.of(), Set.of(), Set.of()));
    }

    /** "Name score" of each match, in order. */
    private static List<String> scores(List<RoomMatch> matches) {
        return matches.stream().map(match -> match.companyName() + " " + match.score()).toList();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        Khách sạn      | khach san
        ĐÀ NẴNG        | da nang
        Wi-Fi, please! | wi fi please
        50% off_now    | 50 off now
        酒店 Tokyo      | 酒店 tokyo
        """)
    void cleansTypedText(String typed, String expected) {
        assertThat(searchTermRepository.toSearchText(typed)).isEqualTo(expected);
    }

    @Test
    void indexesProviderNamesForSubstringSearch() {
        String index = db.sql("SELECT indexdef FROM pg_indexes WHERE indexname = 'ix_provider_summary_search_name'")
            .query(String.class).single();

        assertThat(index).contains("gin", "search_name", "gin_trgm_ops");
    }

    @Test
    void followsTheGuidesWorkedExample() {
        room(provider("Mango Homestay", ProviderType.HOMESTAY), RoomType.DOUBLE, Amenity.FREE_WIFI);
        room(provider("Lotus Homestay", ProviderType.HOMESTAY), RoomType.SINGLE_TWIN, Amenity.FREE_WIFI);
        room(provider("Bamboo Homestay", ProviderType.HOMESTAY), RoomType.BUNK, Amenity.KITCHEN);
        room(provider("Rex Hotel", ProviderType.HOTEL), RoomType.SINGLE_TWIN, Amenity.FREE_WIFI);

        assertThat(scores(search("Single bed, free Wi-Fi homestay"))).containsExactly("Lotus Homestay 2", "Mango Homestay 1");
    }

    @Test
    void findsANameWordAnywhereInTheNameWhateverTheCaseOrAccents() {
        room(provider("Sheraton Saigon", ProviderType.HOTEL), RoomType.DOUBLE);
        room(provider("Nhà nghỉ Đà Lạt", ProviderType.MOTEL_HOSTEL), RoomType.DOUBLE);

        assertThat(scores(search("HE"))).containsExactly("Sheraton Saigon 1");
        assertThat(scores(search("da lat"))).containsExactly("Nhà nghỉ Đà Lạt 2");
        assertThat(scores(search("Đà Lạt"))).containsExactly("Nhà nghỉ Đà Lạt 2");
        assertThat(search("100% _")).isEmpty();   // not wildcards
    }

    @Test
    void ranksAProviderByItsBestRoomThenByName() {
        UUID zen = provider("Zen", ProviderType.HOTEL);
        UUID zenPlain = room(zen, RoomType.DOUBLE, Amenity.KITCHEN);
        UUID zenBest = room(zen, RoomType.SINGLE_TWIN, Amenity.KITCHEN, Amenity.FREE_WIFI);
        UUID anh = room(provider("ánh", ProviderType.HOTEL), RoomType.DOUBLE, Amenity.KITCHEN);
        UUID bao = room(provider("Bao", ProviderType.HOTEL), RoomType.DOUBLE, Amenity.KITCHEN);

        List<RoomMatch> matches = search("twin kitchen wifi");

        assertThat(matches).extracting(RoomMatch::roomId).containsExactly(zenBest, zenPlain, anh, bao);
        assertThat(matches).extracting(RoomMatch::score).containsExactly(3, 1, 1, 1);
        assertThat(matches).extracting(RoomMatch::providerScore).containsExactly(3, 3, 1, 1);
    }

    @Test
    void findsOnlyActiveRoomsOfKnownProvidersInTheCity() {
        UUID hotel = provider("Rex", ProviderType.HOTEL);
        UUID active = room(hotel, RoomType.DOUBLE);
        room(hotel, SAIGON, "DRAFT", RoomType.DOUBLE);
        room(hotel, "AU-SYD", "ACTIVE", RoomType.DOUBLE);
        room(UUID.randomUUID(), RoomType.DOUBLE);   // no Provider Summary yet

        assertThat(search(null)).singleElement().satisfies(match -> {
            assertThat(match.roomId()).isEqualTo(active);
            assertThat(match.score()).isZero();
        });
    }

    @Test
    void limitsToOneProviderAndNeedsNoCity() {
        UUID mine = provider("Mine", ProviderType.HOTEL);
        room(mine, RoomType.DOUBLE);
        room(mine, "AU-SYD", "ACTIVE", RoomType.DOUBLE);
        room(provider("Other", ProviderType.HOTEL), RoomType.DOUBLE);

        assertThat(engine.search(new SearchQuery(null, mine, null, Set.of(), Set.of(), Set.of())))
            .hasSize(2).allMatch(match -> match.providerId().equals(mine));
    }

    @Test
    void aNewSearchTermNeedsNoCode() {
        room(provider("Rex", ProviderType.HOTEL), RoomType.DOUBLE);
        assertThat(search("khách sạn")).isEmpty();

        db.sql("INSERT INTO search_term VALUES ('khach san', 'vi', 'PROVIDER_TYPE', 'HOTEL')").update();
        try {
            assertThat(scores(search("khách sạn"))).containsExactly("Rex 0");
        } finally {
            db.sql("DELETE FROM search_term WHERE language = 'vi'").update();
        }
        assertThatThrownBy(() -> db.sql("INSERT INTO search_term VALUES ('Khách', 'vi', 'PROVIDER_TYPE', 'HOTEL')").update())
            .isInstanceOf(DataIntegrityViolationException.class);   // could never match, so it is refused
    }

    @Test
    void everySeededTermHasACodeTheServiceKnows() {
        List<SearchTerm> terms = db.sql("SELECT term, code_type, code FROM search_term").query(SearchTerm.class).list();

        assertThat(terms).isNotEmpty().allSatisfy(term ->
            SearchCriteria.fromFilters(new SearchQuery(null, null, null, Set.of(), Set.of(), Set.of())).add(term));
    }

    @Test
    void survivesOddInput() {
        room(provider("Rex", ProviderType.HOTEL), RoomType.DOUBLE);

        assertThat(search("!!!")).hasSize(1);   // nothing typed that counts, so nothing to score
        assertThat(search("\0")).hasSize(1);
        assertThat(search("'; DROP TABLE branch; --")).isEmpty();
    }
}
