package shrinejar.roomscanner_catalogueservice.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.search.SearchTerm.CodeType;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/** How typed words become filters. The text is already clean here; the cleaning itself is in SearchDatabaseTest. */
@ExtendWith(MockitoExtension.class)
class SearchBoxReaderTest {

    @Mock
    private SearchTermRepository searchTermRepository;

    private SearchBoxReader reader;

    @BeforeEach
    void setUp() {
        reader = new SearchBoxReader(searchTermRepository);
        lenient().when(searchTermRepository.toSearchText(any())).thenAnswer(call -> call.getArgument(0));
        // Shortest first on purpose: the reader has to put them in order itself
        lenient().when(searchTermRepository.findTermsIn(any())).thenReturn(List.of(
            new SearchTerm("wifi", CodeType.AMENITY, "FREE_WIFI"),
            new SearchTerm("hotel", CodeType.PROVIDER_TYPE, "HOTEL"),
            new SearchTerm("single", CodeType.ROOM_TYPE, "SINGLE_TWIN"),
            new SearchTerm("homestay", CodeType.PROVIDER_TYPE, "HOMESTAY"),
            new SearchTerm("free wifi", CodeType.AMENITY, "FREE_WIFI"),
            new SearchTerm("single bed", CodeType.ROOM_TYPE, "SINGLE_TWIN"),
            new SearchTerm("washing machine", CodeType.AMENITY, "WASHING_MACHINE")));
    }

    private SearchCriteria read(String keyword) {
        return reader.read(new SearchQuery("VN-HCM", null, keyword, Set.of(), Set.of(), Set.of()));
    }

    @Test
    void readsKnownPhrasesAsFiltersAndLeavesNoNameWords() {
        SearchCriteria criteria = read("single bed free wifi homestay");

        assertThat(criteria.providerTypes()).containsExactly(ProviderType.HOMESTAY);
        assertThat(criteria.roomTypes()).containsExactly(RoomType.SINGLE_TWIN);
        assertThat(criteria.amenities()).containsExactly(Amenity.FREE_WIFI);
        assertThat(criteria.nameWords()).isEmpty();
    }

    @Test
    void keepsUnknownWordsAsNameWordsOnceEach() {
        SearchCriteria criteria = read("lotus hotel saigon lotus");

        assertThat(criteria.providerTypes()).containsExactly(ProviderType.HOTEL);
        assertThat(criteria.nameWords()).containsExactly("lotus", "saigon");
    }

    @Test
    void readsARepeatedWordEveryTime() {
        SearchCriteria criteria = read("wifi wifi wifi");

        assertThat(criteria.amenities()).containsExactly(Amenity.FREE_WIFI);
        assertThat(criteria.nameWords()).isEmpty();
    }

    @Test
    void matchesWholeWordsOnly() {
        assertThat(read("singleton").nameWords()).containsExactly("singleton");
        assertThat(read("singleton").roomTypes()).isEmpty();
    }

    @Test
    void doesNotJoinWordsThatHadAPhraseBetweenThem() {
        SearchCriteria criteria = read("washing free wifi machine");

        assertThat(criteria.amenities()).containsExactly(Amenity.FREE_WIFI);
        assertThat(criteria.nameWords()).containsExactly("washing", "machine");
    }

    @Test
    void addsTypedWordsToThePickedFilters() {
        SearchCriteria criteria = reader.read(new SearchQuery("VN-HCM", null, "free wifi",
            Set.of(ProviderType.RESORT), Set.of(RoomType.DOUBLE), Set.of(Amenity.FREE_WIFI, Amenity.KITCHEN)));

        assertThat(criteria.providerTypes()).containsExactly(ProviderType.RESORT);
        assertThat(criteria.roomTypes()).containsExactly(RoomType.DOUBLE);
        assertThat(criteria.amenities()).containsExactlyInAnyOrder(Amenity.FREE_WIFI, Amenity.KITCHEN);
    }

    @Test
    void scoresRoomsOnlyWhenThereIsSomethingToScore() {
        assertThat(read(null).scoresRooms()).isFalse();
        verifyNoInteractions(searchTermRepository);
        assertThat(read("").scoresRooms()).isFalse();
        assertThat(read("hotel").scoresRooms()).isFalse();   // a provider type only narrows
        assertThat(read("lotus").scoresRooms()).isTrue();
        assertThat(read("wifi").scoresRooms()).isTrue();
        assertThat(read("single").scoresRooms()).isTrue();
    }
}
