package shrinejar.roomscanner_catalogueservice.eventpicks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.eventpicks.dto.EventPick;
import shrinejar.roomscanner_catalogueservice.rating.RatingExternalApi;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.SellableSnapshot;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/** Which two providers are recommended for an event, and with which room. */
@ExtendWith(MockitoExtension.class)
class EventPicksServiceTest {

    @Mock
    private SearchExternalApi searchExternalApi;

    @Mock
    private RatingExternalApi ratingExternalApi;

    @Mock
    private ReadModelExternalApi readModelExternalApi;

    @Mock
    private RoomExternalApi roomExternalApi;

    private final List<RoomMatch> matches = new ArrayList<>();
    private final Map<UUID, RoomOffer> offers = new HashMap<>();
    private final Map<UUID, RoomContent> contents = new HashMap<>();
    private EventPicksService service;

    @BeforeEach
    void setUp() {
        // The search answers by provider name, as SearchDatabaseTest shows
        lenient().when(searchExternalApi.search(new SearchQuery("VN-HCM", null, null, Set.of(), Set.of(), Set.of())))
            .thenAnswer(call -> matches.stream().sorted(Comparator.comparing(RoomMatch::searchName)).toList());
        lenient().when(readModelExternalApi.read(any(), isNull())).thenReturn(offers);
        lenient().when(roomExternalApi.activeRooms(any())).thenReturn(contents);
        service = new EventPicksService(searchExternalApi, ratingExternalApi, readModelExternalApi, roomExternalApi);
    }

    private UUID provider(String name, String average, int count) {
        UUID providerId = UUID.randomUUID();
        lenient().when(ratingExternalApi.overall(providerId)).thenReturn(Optional.of(new RatingStatistics(providerId,
            new RatingStatistics.Aggregate(average == null ? null : new BigDecimal(average), count), null, count, List.of(), null)));
        room(providerId, name, name + "'s room", 5000L);
        return providerId;
    }

    private void room(UUID providerId, String provider, String room, Long price) {
        UUID roomId = UUID.randomUUID();
        matches.add(new RoomMatch(roomId, 0, providerId, provider, provider.toLowerCase(), ProviderType.MOTEL_HOSTEL, "https://logo", 0));
        offers.put(roomId, price == null ? RoomOffer.CHECK_AVAILABILITY
            : new RoomOffer(new SellableSnapshot(new Money(price, "USD"), 5, null, null), null));
        contents.put(roomId, new RoomContent(roomId, UUID.randomUUID(), "Branch", "Address", "VN-HCM", "Ho Chi Minh City", room,
            RoomType.BUNK, 2, List.of()));
    }

    private List<EventPick> picks() {
        return service.picksFor("VN-HCM").orElseThrow();
    }

    @Test
    void picksTheTwoBestRatedWithTheirCheapestRoom() {
        provider("Low", "3.9", 900);
        UUID best = provider("Best", "4.8", 3);
        room(best, "Best", "Dorm", 3700L);
        room(best, "Best", "Unknown price", null);
        provider("Second", "4.5", 10);

        List<EventPick> picks = picks();

        assertThat(picks).extracting(EventPick::name).containsExactly("Best", "Second");
        assertThat(picks.getFirst()).isEqualTo(new EventPick(best, "Best", "https://logo", "MOTEL_HOSTEL", new BigDecimal("4.8"),
            new Money(3700, "USD"), "Dorm", RoomType.BUNK));
    }

    @Test
    void theOneWithMoreReviewsWinsATieAndThenTheName() {
        provider("Charlie", "4.50", 10);
        provider("Bravo", "4.5", 10);
        provider("Alpha", "4.5", 9);

        assertThat(picks()).extracting(EventPick::name).containsExactly("Bravo", "Charlie");
    }

    @Test
    void aProviderNobodyRatedFillsAnEmptyPlaceWithoutARating() {
        provider("Alpha", null, 0);
        provider("Bravo", "0", 0);   // no reviews is no rating, whatever average comes with it
        provider("Rated", "1.0", 1);

        assertThat(picks()).extracting(EventPick::name).containsExactly("Rated", "Alpha");
        assertThat(picks().getLast().overallRating()).isNull();
    }

    @Test
    void withoutAPriceTheRoomIsLeftOutToo() {
        UUID provider = provider("Alpha", "4.0", 1);
        offers.replaceAll((roomId, offer) -> RoomOffer.CHECK_AVAILABILITY);

        assertThat(picks()).containsExactly(
            new EventPick(provider, "Alpha", "https://logo", "MOTEL_HOSTEL", new BigDecimal("4.0"), null, null, null));
    }

    @Test
    void aCityWithoutProvidersHasNoPicksAndCpIsNotAsked() {
        assertThat(picks()).isEmpty();
        verifyNoInteractions(ratingExternalApi);
    }

    @Test
    void oneMissingRatingMeansNoAnswerYetAndTheOthersAreNotAskedFor() {
        UUID first = provider("Alpha", "4.0", 1);
        UUID second = provider("Bravo", "4.0", 1);
        lenient().when(ratingExternalApi.overall(first)).thenReturn(Optional.empty());

        assertThat(service.picksFor("VN-HCM")).isEmpty();
        verify(ratingExternalApi, never()).overall(second);
    }
}
