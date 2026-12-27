package shrinejar.roomscanner_catalogueservice.customersearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderPosition;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderSearch;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomSearch;
import shrinejar.roomscanner_catalogueservice.partner.PartnerError;
import shrinejar.roomscanner_catalogueservice.partner.PartnerException;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The rules for CP's search fields, on 15 January 2027 in Ho Chi Minh City. */
@ExtendWith(MockitoExtension.class)
class SearchRequestReaderTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 15);

    @Mock
    private CityExternalApi cityExternalApi;

    private SearchRequestReader reader;

    @BeforeEach
    void setUp() {
        lenient().when(cityExternalApi.findCity(any())).thenReturn(Optional.empty());
        lenient().when(cityExternalApi.findCity("VN-HCM"))
            .thenReturn(Optional.of(new CityView("VN-HCM", "Ho Chi Minh City", "VN", "Asia/Ho_Chi_Minh")));
        lenient().when(cityExternalApi.today(any())).thenReturn(TODAY);
        reader = new SearchRequestReader(cityExternalApi);
    }

    private static ObjectNode smallest() {
        return (ObjectNode) JSON.readTree("{\"cityId\": \"VN-HCM\", \"checkIn\": \"2027-01-15\", \"checkOut\": \"2027-01-18\"}");
    }

    /** "field: issue" of everything the reader refuses the request for. */
    private List<String> problems(JsonNode data) {
        PartnerException refused = catchThrowableOfType(PartnerException.class, () -> reader.providerSearch(data));
        assertThat(refused).as("refused").isNotNull();
        assertThat(refused.error().code()).isEqualTo(PartnerError.INVALID_REQUEST);
        return refused.error().details().stream().map(detail -> detail.field() + ": " + detail.issue()).toList();
    }

    @Test
    void readsTheExampleBothTeamsAgreedOn() {
        ProviderSearch search = reader.providerSearch(JSON.readTree("""
            {"cityId":"VN-HCM","keyword":"wifi","providerTypes":["HOTEL"],"roomTypes":["DOUBLE"],"amenities":["FREE_WIFI"],
             "checkIn":"2027-01-15","checkOut":"2027-01-18","cursor":null,"pageSize":20}"""));

        assertThat(search).isEqualTo(new ProviderSearch(
            new SearchQuery("VN-HCM", null, "wifi", Set.of(ProviderType.HOTEL), Set.of(RoomType.DOUBLE), Set.of(Amenity.FREE_WIFI)),
            new Stay(TODAY, LocalDate.of(2027, 1, 18)), null, 20));
    }

    @Test
    void onlyTheCityAndTheDatesAreNeeded() {
        ProviderSearch search = reader.providerSearch(smallest().put("keyword", " "));

        assertThat(search.query()).isEqualTo(new SearchQuery("VN-HCM", null, null, Set.of(), Set.of(), Set.of()));
        assertThat(search.pageSize()).isEqualTo(20);
        assertThat(search.after()).isNull();
    }

    @Test
    void readsTheCursorOfThePageBefore() {
        ProviderPosition last = new ProviderPosition(2, "lotus homestay", UUID.randomUUID());

        assertThat(reader.providerSearch(smallest().put("cursor", last.toCursor())).after()).isEqualTo(last);
    }

    @Test
    void namesEveryWrongFieldAtOnce() {
        assertThat(problems(JSON.readTree("""
            {"cityId": "FR-PAR", "providerTypes": ["HOTEL", "CASTLE"], "roomTypes": "DOUBLE", "amenities": ["PRIVATE_BATHROOM"],
             "checkIn": "15/01/2027", "cursor": "page-2", "pageSize": 51}"""))).containsExactly(
            "cityId: Is not in the city list",
            "providerTypes: Must be a list of RESORT, HOTEL, MOTEL_HOSTEL, HOMESTAY",
            "roomTypes: Must be a list of BUNK, SINGLE_TWIN, DOUBLE",
            "amenities: Must be a list of FREE_WIFI, KITCHEN, WASHING_MACHINE, PETS_ALLOWED",
            "checkIn: Must be a date like 2027-01-15",
            "checkOut: Is required",
            "cursor: Send the nextCursor of the previous page, or leave it out",
            "pageSize: Must be a whole number from 1 to 50");
    }

    @Test
    void aRequestWithoutDataSaysWhatIsNeeded() {
        assertThat(problems(JSON.nullNode())).containsExactly("cityId: Is required", "checkIn: Is required", "checkOut: Is required")
            .isEqualTo(problems(JSON.missingNode()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        2027-01-14          | 2027-01-16 | checkIn: Must not be before today in the city's time zone
        2027-01-20          | 2027-01-20 | checkOut: Must be after checkIn
        2027-01-15          | 2027-02-15 | checkOut: A stay is at most 30 nights
        2027-01-15T00:00:00 | 2027-01-16 | checkIn: Must be a date like 2027-01-15
        """)
    void checksTheStay(String checkIn, String checkOut, String problem) {
        assertThat(problems(smallest().put("checkIn", checkIn).put("checkOut", checkOut))).containsExactly(problem);
    }

    @Test
    void aProvidersRoomsTakeTheSameFieldsPlusTheProvider() {
        UUID providerId = UUID.randomUUID();

        // CP may send the paging fields; there are no pages, so they are not looked at
        RoomSearch search = reader.roomSearch(smallest().put("providerId", providerId.toString()).put("cursor", "x").put("pageSize", 999)
            .set("roomTypes", JSON.readTree("[\"BUNK\"]")));

        assertThat(search).isEqualTo(new RoomSearch(
            new SearchQuery("VN-HCM", providerId, null, Set.of(), Set.of(RoomType.BUNK), Set.of()),
            new Stay(TODAY, LocalDate.of(2027, 1, 18))));
    }

    @Test
    void aProvidersRoomsNeedAValidProvider() {
        PartnerException missing = catchThrowableOfType(PartnerException.class, () -> reader.roomSearch(smallest()));
        PartnerException wrong = catchThrowableOfType(PartnerException.class, () -> reader.roomSearch(smallest().put("providerId", "rex")));

        assertThat(missing.error().details()).containsExactly(new PartnerError.Detail("providerId", "Is required"));
        assertThat(wrong.error().details()).containsExactly(new PartnerError.Detail("providerId", "Must be a UUID"));
    }

    @Test
    void thirtyNightsAndAHundredCharactersAreStillFine() {
        assertThat(reader.providerSearch(smallest().put("checkOut", "2027-02-14").put("keyword", "k".repeat(100)).put("pageSize", 50))
            .pageSize()).isEqualTo(50);
        assertThat(problems(smallest().put("keyword", "k".repeat(101)))).containsExactly("keyword: Must have 1 to 100 characters");
        assertThat(problems(smallest().put("pageSize", 0))).hasSize(1);
        assertThat(problems(smallest().put("cityId", 5))).containsExactly("cityId: Must be text");
    }
}
