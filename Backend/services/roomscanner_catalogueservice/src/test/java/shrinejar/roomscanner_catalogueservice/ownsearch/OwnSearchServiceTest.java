package shrinejar.roomscanner_catalogueservice.ownsearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchForm;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchPage;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchResult;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchResult.Rating;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchResult.RoomSummary;
import shrinejar.roomscanner_catalogueservice.rating.RatingExternalApi;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.SellableSnapshot;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;
import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;

/** What a provider may ask for and what it sees, on 15 January 2027. The matching is tested with the search engine. */
@ExtendWith(MockitoExtension.class)
class OwnSearchServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final UUID BRANCH = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 15);
    private static final RatingStatistics STATISTICS = new RatingStatistics(PROVIDER,
        new RatingStatistics.Aggregate(new BigDecimal("4.5"), 2), null, 2,
        List.of(new RatingStatistics.Comment("review-1842", 5, "Quiet room.", "2026-12-11T04:30:00Z")), null);

    @Mock
    private SearchExternalApi searchExternalApi;

    @Mock
    private ReadModelExternalApi readModelExternalApi;

    @Mock
    private RoomExternalApi roomExternalApi;

    @Mock
    private CityExternalApi cityExternalApi;

    @Mock
    private RatingExternalApi ratingExternalApi;

    private final List<RoomMatch> matches = new ArrayList<>();
    private final Map<UUID, RoomOffer> offers = new HashMap<>();
    private final Map<UUID, RoomContent> contents = new HashMap<>();
    private OwnSearchService service;

    @BeforeEach
    void setUp() {
        lenient().when(searchExternalApi.search(any())).thenReturn(matches);
        lenient().when(readModelExternalApi.read(any(), any())).thenReturn(offers);
        lenient().when(roomExternalApi.activeRooms(any())).thenReturn(contents);
        lenient().when(cityExternalApi.findCity(any())).thenReturn(Optional.empty());
        lenient().when(cityExternalApi.findCity("VN-HCM"))
            .thenReturn(Optional.of(new CityView("VN-HCM", "Ho Chi Minh City", "VN", "Asia/Ho_Chi_Minh")));
        lenient().when(cityExternalApi.today(any())).thenReturn(TODAY);
        lenient().when(ratingExternalApi.overall(PROVIDER)).thenReturn(Optional.of(STATISTICS));
        service = new OwnSearchService(searchExternalApi, readModelExternalApi, roomExternalApi, cityExternalApi, ratingExternalApi);
    }

    private static OwnSearchForm nothing() {
        return new OwnSearchForm(null, null, null, null, null, null, null, null, null, null);
    }

    private static OwnSearchForm page(String cursor, Integer limit) {
        return new OwnSearchForm(null, null, null, null, null, null, null, null, cursor, limit);
    }

    private static OwnSearchForm dates(LocalDate checkIn, LocalDate checkOut) {
        return new OwnSearchForm("VN-HCM", null, null, null, null, checkIn, checkOut, null, null, null);
    }

    private static RoomOffer offer(long price, Integer free) {
        return new RoomOffer(new SellableSnapshot(new Money(price, "USD"), 5, null, null), free);
    }

    private UUID room(String name, int score, RoomOffer offer, RoomType type, int capacity, Amenity... amenities) {
        UUID roomId = UUID.randomUUID();
        matches.add(new RoomMatch(roomId, score, PROVIDER, "Rex", "rex", ProviderType.HOTEL, "https://logo/rex", 9));
        offers.put(roomId, offer);
        contents.put(roomId, new RoomContent(roomId, BRANCH, "Riverside", "1 Le Loi", "VN-HCM", "Ho Chi Minh City", name, type, capacity,
            List.of(amenities)));
        return roomId;
    }

    private static List<String> names(OwnSearchPage page) {
        return page.providers().stream().flatMap(provider -> provider.roomSummaries().stream()).map(RoomSummary::name).toList();
    }

    @Test
    void showsTheProvidersRoomsWithItsRatingAndComments() {
        UUID twin = room("Twin", 2, offer(8000, 1), RoomType.SINGLE_TWIN, 2, Amenity.FREE_WIFI);
        UUID bunk = room("Bunk", 1, RoomOffer.CHECK_AVAILABILITY, RoomType.BUNK, 1, Amenity.FREE_WIFI, Amenity.KITCHEN);

        OwnSearchPage page = service.search(PROVIDER, dates(TODAY, TODAY.plusDays(2)));

        assertThat(page).isEqualTo(new OwnSearchPage(List.of(new OwnSearchResult(PROVIDER, "Rex", "https://logo/rex", ProviderType.HOTEL,
            List.of(Amenity.FREE_WIFI, Amenity.KITCHEN), List.of(RoomType.BUNK, RoomType.SINGLE_TWIN),
            List.of(
                new RoomSummary(twin, "Twin", RoomType.SINGLE_TWIN, BRANCH, "Riverside", List.of(Amenity.FREE_WIFI), 1,
                    new Money(8000, "USD"), null),
                new RoomSummary(bunk, "Bunk", RoomType.BUNK, BRANCH, "Riverside", List.of(Amenity.FREE_WIFI, Amenity.KITCHEN), null,
                    null, "CHECK_AVAILABILITY")),
            new Rating(STATISTICS.overall(), STATISTICS.comments(), null))), null));
        verify(ratingExternalApi, times(1)).overall(PROVIDER);
    }

    @Test
    void theSearchIsAlwaysLimitedToTheCaller() {
        service.search(PROVIDER, new OwnSearchForm("VN-HCM", "wifi", "Motel/Hostel", RoomType.BUNK, Set.of(Amenity.KITCHEN),
            null, null, null, null, null));
        service.search(PROVIDER, new OwnSearchForm(null, " ", null, null, null, null, null, null, null, null));

        ArgumentCaptor<SearchQuery> asked = ArgumentCaptor.forClass(SearchQuery.class);
        verify(searchExternalApi, times(2)).search(asked.capture());
        assertThat(asked.getAllValues()).containsExactly(
            new SearchQuery("VN-HCM", PROVIDER, "wifi", Set.of(ProviderType.MOTEL_HOSTEL), Set.of(RoomType.BUNK), Set.of(Amenity.KITCHEN)),
            new SearchQuery(null, PROVIDER, null, Set.of(), Set.of(), Set.of()));
    }

    @Test
    void withoutDatesTheQuantityIsEveryRoomOfTheKind() {
        room("Twin", 0, offer(8000, null), RoomType.SINGLE_TWIN, 2);

        RoomSummary room = service.search(PROVIDER, nothing()).providers().getFirst().roomSummaries().getFirst();

        assertThat(room.quantityAvailable()).isEqualTo(5);
        assertThat(room.pricePerNight()).isEqualTo(new Money(8000, "USD"));
        assertThat(room.availabilityStatus()).isNull();
        verify(readModelExternalApi).read(any(), isNull());
    }

    @Test
    void leavesOutFullRoomsSmallRoomsAndRoomsTakenOffSale() {
        room("full", 0, offer(8000, 0), RoomType.DOUBLE, 4);
        room("small", 0, offer(8000, 1), RoomType.DOUBLE, 2);
        contents.remove(room("gone", 0, offer(8000, 1), RoomType.DOUBLE, 4));
        room("fits", 0, offer(8000, 1), RoomType.DOUBLE, 3);

        assertThat(names(service.search(PROVIDER, new OwnSearchForm(null, null, null, null, null, TODAY, TODAY.plusDays(1), 3, null, null))))
            .containsExactly("fits");
        verify(readModelExternalApi).read(any(), eq(new Stay(TODAY, TODAY.plusDays(1))));
    }

    @Test
    void showsTheRoomsEvenWhenCpCannotGiveTheRating() {
        lenient().when(ratingExternalApi.overall(PROVIDER)).thenReturn(Optional.empty());
        room("Twin", 0, offer(8000, 1), RoomType.SINGLE_TWIN, 2);

        OwnSearchPage page = service.search(PROVIDER, nothing());

        assertThat(names(page)).containsExactly("Twin");
        assertThat(page.providers().getFirst().rating()).isEqualTo(new Rating(null, null, "UNAVAILABLE"));
    }

    @Test
    void nothingFoundIsAnEmptyPageAndCpIsNotAsked() {
        assertThat(service.search(PROVIDER, nothing())).isEqualTo(new OwnSearchPage(List.of(), null));
        verifyNoInteractions(ratingExternalApi);
    }

    @Test
    void pagesThroughEveryRoomOnceBestMatchFirst() {
        for (int i = 0; i < 5; i++) {
            room("room " + i, i, offer(8000, 1), RoomType.DOUBLE, 2);
        }

        OwnSearchPage first = service.search(PROVIDER, page(null, 2));
        matches.removeIf(match -> match.score() == 3);   // the first page's last room is gone; its cursor still works
        OwnSearchPage second = service.search(PROVIDER, page(first.nextCursor(), 2));
        OwnSearchPage third = service.search(PROVIDER, page(second.nextCursor(), 2));

        assertThat(names(first)).containsExactly("room 4", "room 3");
        assertThat(names(second)).containsExactly("room 2", "room 1");
        assertThat(names(third)).containsExactly("room 0");
        assertThat(third.nextCursor()).isNull();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
        "FR-PAR, -,     -,          -,          -, -,    -,  cityId",
        "-,      Hotels, -,         -,          -, -,    -,  providerType",
        "-,      HOTEL, -,          -,          -, -,    -,  providerType",
        "-,      -,     2027-01-20, -,          -, -,    -,  checkOut",
        "-,      -,     -,          2027-01-20, -, -,    -,  checkIn",
        "-,      -,     2027-01-14, 2027-01-20, -, -,    -,  checkIn",
        "-,      -,     2027-01-20, 2027-01-20, -, -,    -,  checkOut",
        "-,      -,     2027-01-15, 2027-02-15, -, -,    -,  checkOut",
        "-,      -,     -,          -,          0, -,    -,  guests",
        "-,      -,     -,          -,          -, next, -,  cursor",
        "-,      -,     -,          -,          -, -,    51, limit",
    })
    void namesTheParameterItCannotUse(String cityId, String providerType, LocalDate checkIn, LocalDate checkOut, Integer guests,
        String cursor, Integer limit, String wrong) {
        OwnSearchForm form = new OwnSearchForm(cityId, null, providerType, null, null, checkIn, checkOut, guests, cursor, limit);

        BadParameterException refused = catchThrowableOfType(BadParameterException.class, () -> service.search(PROVIDER, form));

        assertThat(refused.parameter()).isEqualTo(wrong);
        verify(searchExternalApi, never()).search(any());
    }

    @Test
    void aTermHasAtMostAHundredCharacters() {
        OwnSearchForm form = new OwnSearchForm(null, "t".repeat(101), null, null, null, null, null, null, null, null);

        assertThat(catchThrowableOfType(BadParameterException.class, () -> service.search(PROVIDER, form)).parameter()).isEqualTo("term");
    }
}
