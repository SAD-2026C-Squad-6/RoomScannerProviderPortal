package shrinejar.roomscanner_catalogueservice.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.search.SearchTerm.CodeType;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/** The engine joins the two halves: typed words become filters, and the repository narrows and scores with them. */
@ExtendWith(MockitoExtension.class)
class SearchEngineTest {

    @Mock
    private SearchTermRepository searchTermRepository;

    @Mock
    private RoomSearchRepository roomSearchRepository;

    private SearchExternalApi engine;

    @BeforeEach
    void setUp() {
        engine = new SearchEngine(new SearchBoxReader(searchTermRepository), roomSearchRepository);
    }

    @Test
    void passesTheCityProviderAndReadFiltersToTheRepository() {
        UUID providerId = UUID.randomUUID();
        when(searchTermRepository.toSearchText("Lotus free WiFi")).thenReturn("lotus free wifi");
        when(searchTermRepository.findTermsIn(" lotus free wifi ")).thenReturn(List.of(
            new SearchTerm("free wifi", CodeType.AMENITY, "FREE_WIFI")));
        RoomMatch match = new RoomMatch(UUID.randomUUID(), 2, providerId, "Lotus Homestay", "lotus homestay", ProviderType.HOMESTAY, null, 2);
        when(roomSearchRepository.findMatches(eq("VN-HCM"), eq(providerId), any())).thenReturn(List.of(match));

        List<RoomMatch> found = engine.search(new SearchQuery("VN-HCM", providerId, "Lotus free WiFi",
            Set.of(ProviderType.HOMESTAY), Set.of(RoomType.DOUBLE), Set.of()));

        assertThat(found).containsExactly(match);
        ArgumentCaptor<SearchCriteria> criteria = ArgumentCaptor.forClass(SearchCriteria.class);
        verify(roomSearchRepository).findMatches(eq("VN-HCM"), eq(providerId), criteria.capture());
        assertThat(criteria.getValue().providerTypes()).containsExactly(ProviderType.HOMESTAY);
        assertThat(criteria.getValue().roomTypes()).containsExactly(RoomType.DOUBLE);
        assertThat(criteria.getValue().amenities()).containsExactly(Amenity.FREE_WIFI);
        assertThat(criteria.getValue().nameWords()).containsExactly("lotus");
    }

    @Test
    void returnsAnEmptyListWhenNothingMatches() {
        when(roomSearchRepository.findMatches(eq(null), eq(null), any())).thenReturn(List.of());

        assertThat(engine.search(new SearchQuery(null, null, null, Set.of(), Set.of(), Set.of()))).isEmpty();
    }
}
