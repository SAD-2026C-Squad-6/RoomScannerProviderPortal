package shrinejar.roomscanner_catalogueservice.customersearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;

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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomPage;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomSearch;
import shrinejar.roomscanner_catalogueservice.image.ImageExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.DiscountSnapshot;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.SellableSnapshot;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/** One provider's rooms: free ones only, in order, with everything CP's page shows. */
@ExtendWith(MockitoExtension.class)
class ProviderRoomsServiceTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final SearchQuery QUERY = new SearchQuery("VN-HCM", PROVIDER, null, Set.of(), Set.of(RoomType.DOUBLE), Set.of());
    private static final SearchQuery ALL_ITS_ROOMS = new SearchQuery(null, PROVIDER, null, Set.of(), Set.of(), Set.of());
    private static final Stay STAY = new Stay(LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 18));
    private static final DiscountSnapshot DISCOUNT =
        new DiscountSnapshot(UUID.randomUUID(), "Spring Premium 10%", "PERCENT", BigDecimal.TEN, null, null);

    @Mock
    private SearchExternalApi searchExternalApi;

    @Mock
    private ReadModelExternalApi readModelExternalApi;

    @Mock
    private RoomExternalApi roomExternalApi;

    @Mock
    private ImageExternalApi imageExternalApi;

    private final List<RoomMatch> matches = new ArrayList<>();
    private final Map<UUID, RoomOffer> offers = new HashMap<>();
    private final Map<UUID, RoomContent> contents = new HashMap<>();
    private final Map<UUID, List<ImageSummary>> images = new HashMap<>();
    private ProviderRoomsService service;

    @BeforeEach
    void setUp() {
        lenient().when(searchExternalApi.search(QUERY)).thenReturn(matches);
        lenient().when(searchExternalApi.search(ALL_ITS_ROOMS)).thenReturn(List.of());
        lenient().when(readModelExternalApi.read(any(), eq(STAY))).thenReturn(offers);
        lenient().when(roomExternalApi.activeRooms(any())).thenReturn(contents);
        lenient().when(imageExternalApi.summariesFor(any())).thenReturn(images);
        service = new ProviderRoomsService(searchExternalApi, readModelExternalApi, roomExternalApi, imageExternalApi);
    }

    private static RoomOffer offer(long price, int free) {
        return new RoomOffer(new SellableSnapshot(new Money(price, "USD"), 5, DISCOUNT, null), free);
    }

    private static RoomMatch match(UUID roomId, int score) {
        return new RoomMatch(roomId, score, PROVIDER, "Rex", "rex", ProviderType.HOTEL, null, 9);
    }

    private UUID room(String name, int score, RoomOffer offer) {
        UUID roomId = UUID.randomUUID();
        matches.add(match(roomId, score));
        offers.put(roomId, offer);
        contents.put(roomId, new RoomContent(roomId, PROVIDER, "Riverside", "1 Le Loi", "VN-HCM", "Ho Chi Minh City", name, RoomType.DOUBLE,
            2, List.of(Amenity.KITCHEN)));
        return roomId;
    }

    private List<RoomResult> rooms() {
        return service.rooms(new RoomSearch(QUERY, STAY)).orElseThrow().rooms();
    }

    @Test
    void showsEverythingAboutAFreeRoom() {
        UUID roomId = room("River view", 1, offer(9000, 2));
        images.put(roomId, List.of(new ImageSummary(UUID.randomUUID(), "https://img/1s", "https://img/1", "image/jpeg", 0),
            new ImageSummary(UUID.randomUUID(), "https://img/2s", "https://img/2", "image/png", 1)));

        assertThat(service.rooms(new RoomSearch(QUERY, STAY))).contains(new RoomPage(List.of(new RoomResult(
            roomId, PROVIDER, "Riverside", "1 Le Loi", "VN-HCM", "Ho Chi Minh City", "River view", RoomType.DOUBLE, 2,
            List.of(Amenity.KITCHEN), List.of("https://img/1", "https://img/2"), 2, new Money(9000, "USD"), DISCOUNT)), null));
    }

    @Test
    void bestMatchFirstThenTheCheapestAndUnknownPricesLast() {
        room("unknown", 1, RoomOffer.CHECK_AVAILABILITY);
        room("dear", 1, offer(9000, 1));
        room("cheap", 1, offer(4000, 1));
        room("best match", 2, offer(20000, 1));

        assertThat(rooms()).extracting(RoomResult::name).containsExactly("best match", "cheap", "dear", "unknown");
        assertThat(rooms().getLast()).satisfies(room -> {
            assertThat(room.quantityAvailable()).isNull();
            assertThat(room.pricePerNight()).isNull();
            assertThat(room.premiumDiscount()).isNull();
            assertThat(room.images()).isEmpty();
        });
    }

    @Test
    void leavesOutFullRoomsAndRoomsTakenOffSaleMeanwhile() {
        room("full", 1, offer(4000, 0));
        contents.remove(room("gone", 1, offer(4000, 1)));
        room("free", 1, offer(9000, 1));

        assertThat(rooms()).extracting(RoomResult::name).containsExactly("free");
    }

    @Test
    void nothingFreeIsAnEmptyListAndSoIsNothingThatMatches() {
        lenient().when(searchExternalApi.search(ALL_ITS_ROOMS)).thenReturn(List.of(match(UUID.randomUUID(), 0)));
        assertThat(rooms()).isEmpty();

        room("full", 1, offer(4000, 0));
        assertThat(rooms()).isEmpty();
    }

    @Test
    void aProviderWithoutAnyRoomOnSaleIsNotFound() {
        assertThat(service.rooms(new RoomSearch(QUERY, STAY))).isEqualTo(Optional.empty());
    }
}
