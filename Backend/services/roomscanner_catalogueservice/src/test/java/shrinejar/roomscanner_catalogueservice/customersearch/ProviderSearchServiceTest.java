package shrinejar.roomscanner_catalogueservice.customersearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderPage;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderPosition;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderResult;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderSearch;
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
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/** Free rooms, prices, grouping and pages; the matching itself is the search engine's and is tested there. */
@ExtendWith(MockitoExtension.class)
class ProviderSearchServiceTest {

    private static final SearchQuery QUERY = new SearchQuery("VN-HCM", null, null, Set.of(), Set.of(), Set.of());
    private static final Stay STAY = new Stay(LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 18));

    @Mock
    private SearchExternalApi searchExternalApi;

    @Mock
    private ReadModelExternalApi readModelExternalApi;

    @Mock
    private RoomExternalApi roomExternalApi;

    private final List<RoomMatch> matches = new ArrayList<>();
    private final Map<UUID, RoomOffer> offers = new HashMap<>();
    private final Map<UUID, RoomContent> contents = new HashMap<>();
    private ProviderSearchService service;

    @BeforeEach
    void setUp() {
        lenient().when(searchExternalApi.search(QUERY)).thenReturn(matches);
        lenient().when(readModelExternalApi.read(any(), eq(STAY))).thenAnswer(call -> only(offers, call.getArgument(0)));
        lenient().when(roomExternalApi.activeRooms(any())).thenAnswer(call -> only(contents, call.getArgument(0)));
        service = new ProviderSearchService(searchExternalApi, readModelExternalApi, roomExternalApi);
    }

    private static <T> Map<UUID, T> only(Map<UUID, T> all, Collection<UUID> ids) {
        Map<UUID, T> some = new LinkedHashMap<>();
        ids.stream().filter(all::containsKey).forEach(id -> some.put(id, all.get(id)));
        return some;
    }

    private static RoomOffer offer(long price, int free) {
        return new RoomOffer(new SellableSnapshot(new Money(price, "USD"), 5, null, null), free);
    }

    private UUID room(UUID providerId, String name, int providerScore, RoomOffer offer, RoomType type, Amenity... amenities) {
        UUID roomId = UUID.randomUUID();
        matches.add(new RoomMatch(roomId, providerScore, providerId, name, name.toLowerCase(), ProviderType.HOTEL, "https://logo/" + name,
            providerScore));
        offers.put(roomId, offer);
        contents.put(roomId, new RoomContent(roomId, UUID.randomUUID(), "Branch", "Address", "VN-HCM", "Ho Chi Minh City", "Room", type, 2,
            List.of(amenities)));
        return roomId;
    }

    private UUID provider(String name, int score, RoomOffer offer) {
        UUID providerId = UUID.randomUUID();
        room(providerId, name, score, offer, RoomType.DOUBLE);
        return providerId;
    }

    private ProviderPage search(int pageSize, String cursor) {
        return service.search(new ProviderSearch(QUERY, STAY,
            cursor == null ? null : ProviderPosition.fromCursor(cursor).orElseThrow(), pageSize));
    }

    private static List<String> names(ProviderPage page) {
        return page.providers().stream().map(ProviderResult::name).toList();
    }

    @Test
    void groupsAProvidersRoomsWithItsPriceRangeAndTheirSum() {
        UUID rex = UUID.randomUUID();
        UUID twin = room(rex, "Rex", 0, offer(8000, 1), RoomType.SINGLE_TWIN, Amenity.FREE_WIFI, Amenity.KITCHEN);
        UUID bunk = room(rex, "Rex", 0, offer(5000, 2), RoomType.BUNK, Amenity.FREE_WIFI);

        ProviderPage page = search(20, null);

        assertThat(page.hasMore()).isFalse();
        assertThat(page.nextCursor()).isNull();
        assertThat(page.providers()).containsExactly(new ProviderResult(rex, "Rex", "HOTEL", "https://logo/Rex",
            List.of(RoomType.BUNK, RoomType.SINGLE_TWIN), List.of(Amenity.FREE_WIFI, Amenity.KITCHEN),
            new Money(5000, "USD"), new Money(8000, "USD"), 3,
            List.of(new ProviderResult.RoomSummary(twin, RoomType.SINGLE_TWIN, 1, new Money(8000, "USD")),
                new ProviderResult.RoomSummary(bunk, RoomType.BUNK, 2, new Money(5000, "USD")))));
    }

    @Test
    void leavesOutFullRoomsAndProvidersWithNothingFree() {
        UUID rex = UUID.randomUUID();
        UUID free = room(rex, "Rex", 0, offer(8000, 1), RoomType.DOUBLE);
        room(rex, "Rex", 0, offer(100, 0), RoomType.BUNK, Amenity.PETS_ALLOWED);
        provider("Full", 0, offer(5000, 0));

        ProviderPage page = search(20, null);

        assertThat(names(page)).containsExactly("Rex");
        assertThat(page.providers().getFirst()).satisfies(result -> {
            assertThat(result.roomSummaries()).extracting(ProviderResult.RoomSummary::roomId).containsExactly(free);
            assertThat(result.roomTypes()).containsExactly(RoomType.DOUBLE);
            assertThat(result.amenities()).isEmpty();
            assertThat(result.lowestPricePerNight()).isEqualTo(new Money(8000, "USD"));
        });
    }

    @Test
    void aRoomTheReadModelCannotTellAboutStaysWithoutPriceOrQuantity() {
        provider("Unknown", 0, RoomOffer.CHECK_AVAILABILITY);
        UUID mixed = UUID.randomUUID();
        room(mixed, "Mixed", 0, RoomOffer.CHECK_AVAILABILITY, RoomType.DOUBLE);
        room(mixed, "Mixed", 0, offer(7000, 4), RoomType.DOUBLE);

        List<ProviderResult> results = search(20, null).providers();

        assertThat(results.get(0)).satisfies(result -> {
            assertThat(result.quantityAvailable()).isEqualTo(4);
            assertThat(result.lowestPricePerNight()).isEqualTo(result.highestPricePerNight()).isEqualTo(new Money(7000, "USD"));
            assertThat(result.roomSummaries()).hasSize(2);
        });
        assertThat(results.get(1)).satisfies(result -> {
            assertThat(result.name()).isEqualTo("Unknown");
            assertThat(result.quantityAvailable()).isNull();   // not 0, which would read as full
            assertThat(result.lowestPricePerNight()).isNull();
            assertThat(result.highestPricePerNight()).isNull();
        });
    }

    @Test
    void pagesThroughEveryProviderOnceBestScoreFirstThenByName() {
        for (String name : List.of("Echo", "Bravo", "Delta", "Alpha")) {
            provider(name, 1, offer(5000, 1));
        }
        provider("Zulu", 3, offer(5000, 1));

        ProviderPage first = search(2, null);
        ProviderPage second = search(2, first.nextCursor());
        ProviderPage third = search(2, second.nextCursor());

        assertThat(names(first)).containsExactly("Zulu", "Alpha");
        assertThat(names(second)).containsExactly("Bravo", "Delta");
        assertThat(names(third)).containsExactly("Echo");
        assertThat(List.of(first.hasMore(), second.hasMore(), third.hasMore())).containsExactly(true, true, false);
        assertThat(third.nextCursor()).isNull();
    }

    @Test
    void theNextPageStartsInTheRightPlaceEvenIfTheLastProviderIsGone() {
        for (String name : List.of("Alpha", "Bravo", "Charlie", "Delta")) {
            provider(name, 0, offer(5000, 1));
        }
        String cursor = search(2, null).nextCursor();
        matches.removeIf(match -> match.companyName().equals("Bravo"));

        assertThat(names(search(2, cursor))).containsExactly("Charlie", "Delta");
    }

    @Test
    void readsPricesOnceForTwoPagesOfProvidersAndAgainOnlyWhenTooManyWereFull() {
        for (int i = 10; i < 20; i++) {
            provider("P" + i, 0, offer(5000, 1));
        }
        assertThat(names(search(2, null))).containsExactly("P10", "P11");
        verify(readModelExternalApi, times(1)).read(any(), eq(STAY));

        matches.stream().limit(7).forEach(match -> offers.put(match.roomId(), offer(5000, 0)));
        assertThat(names(search(2, null))).containsExactly("P17", "P18");
        verify(readModelExternalApi, times(1 + 3)).read(any(), eq(STAY));
    }

    @Test
    void aRoomTakenOffSaleMeanwhileIsLeftOut() {
        UUID gone = provider("Gone", 0, offer(5000, 1));
        provider("Here", 0, offer(5000, 1));
        contents.remove(matches.stream().filter(match -> match.providerId().equals(gone)).findFirst().orElseThrow().roomId());

        assertThat(names(search(20, null))).containsExactly("Here");
    }

    @Test
    void noMatchIsAnEmptyPage() {
        assertThat(search(20, null)).isEqualTo(new ProviderPage(List.of(), null, false));
        verify(readModelExternalApi, never()).read(any(), any());
    }
}
