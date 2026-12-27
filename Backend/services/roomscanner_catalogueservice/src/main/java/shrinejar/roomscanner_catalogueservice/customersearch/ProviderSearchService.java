package shrinejar.roomscanner_catalogueservice.customersearch;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderPage;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderPosition;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderResult;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderResult.RoomSummary;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderSearch;
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;

/** K2: matches rooms, keeps the free ones and groups them by provider. */
@Service
class ProviderSearchService implements ProviderSearchApi {

    // Providers read together, times the page size: a page is rarely short after full rooms drop out (guide, "Availability")
    private static final int OVER_FETCH = 2;

    private final SearchExternalApi searchExternalApi;
    private final ReadModelExternalApi readModelExternalApi;
    private final RoomExternalApi roomExternalApi;

    ProviderSearchService(
        SearchExternalApi searchExternalApi,
        ReadModelExternalApi readModelExternalApi,
        RoomExternalApi roomExternalApi) {
        this.searchExternalApi = searchExternalApi;
        this.readModelExternalApi = readModelExternalApi;
        this.roomExternalApi = roomExternalApi;
    }

    /** A provider and its matching rooms that can be booked for the stay, each with its price and free rooms. */
    private record Found(ProviderPosition position, RoomMatch provider, Map<UUID, RoomOffer> offers) {}

    @Override
    public ProviderPage search(ProviderSearch search) {
        TreeMap<ProviderPosition, List<RoomMatch>> matches = new TreeMap<>();
        for (RoomMatch match : searchExternalApi.search(search.query())) {
            matches.computeIfAbsent(new ProviderPosition(match.providerScore(), match.searchName(), match.providerId()),
                position -> new ArrayList<>()).add(match);
        }
        List<List<RoomMatch>> candidates =
            List.copyOf((search.after() == null ? matches : matches.tailMap(search.after(), false)).values());

        // One Redis round trip is almost always enough; another only when too many rooms were full
        List<Found> found = new ArrayList<>();
        int step = search.pageSize() * OVER_FETCH;
        for (int from = 0; from < candidates.size() && found.size() <= search.pageSize(); from += step) {
            found.addAll(withFreeRooms(candidates.subList(from, Math.min(from + step, candidates.size())), search.stay()));
        }
        boolean hasMore = found.size() > search.pageSize();
        List<Found> page = hasMore ? found.subList(0, search.pageSize()) : found;
        return new ProviderPage(results(page), hasMore ? page.getLast().position().toCursor() : null, hasMore);
    }

    private List<Found> withFreeRooms(List<List<RoomMatch>> providers, Stay stay) {
        Map<UUID, RoomOffer> offers = readModelExternalApi.read(
            providers.stream().flatMap(Collection::stream).map(RoomMatch::roomId).toList(), stay);
        List<Found> found = new ArrayList<>();
        for (List<RoomMatch> rooms : providers) {
            Map<UUID, RoomOffer> free = new LinkedHashMap<>();
            for (RoomMatch room : rooms) {
                RoomOffer offer = offers.get(room.roomId());
                if (offer.bookable()) {
                    free.put(room.roomId(), offer);
                }
            }
            if (!free.isEmpty()) {
                RoomMatch provider = rooms.getFirst();
                found.add(new Found(new ProviderPosition(provider.providerScore(), provider.searchName(), provider.providerId()),
                    provider, free));
            }
        }
        return found;
    }

    private List<ProviderResult> results(List<Found> page) {
        Map<UUID, RoomContent> rooms = roomExternalApi.activeRooms(
            page.stream().flatMap(found -> found.offers().keySet().stream()).toList());
        return page.stream().map(found -> result(found, rooms)).filter(result -> !result.roomSummaries().isEmpty()).toList();
    }

    private static ProviderResult result(Found found, Map<UUID, RoomContent> allRooms) {
        // A room taken off sale since the search is left out
        List<RoomContent> rooms = found.offers().keySet().stream().map(allRooms::get).filter(Objects::nonNull).toList();
        List<RoomOffer> offers = rooms.stream().map(room -> found.offers().get(room.roomId())).toList();
        List<Money> prices = offers.stream().filter(RoomOffer::known).map(offer -> offer.sellable().pricePerNight())
            .sorted(Comparator.comparingLong(Money::amount)).toList();
        RoomMatch provider = found.provider();
        return new ProviderResult(provider.providerId(), provider.companyName(), provider.providerType().name(), provider.logoUrl(),
            offered(rooms, room -> Stream.of(room.roomType())),
            offered(rooms, room -> room.amenities().stream()),
            prices.isEmpty() ? null : prices.getFirst(),
            prices.isEmpty() ? null : prices.getLast(),
            prices.isEmpty() ? null : ReadModelExternalApi.totalAvailable(offers),
            rooms.stream().map(room -> summary(room, found.offers().get(room.roomId()))).toList());
    }

    private static <T extends Comparable<T>> List<T> offered(List<RoomContent> rooms, Function<RoomContent, Stream<T>> what) {
        return rooms.stream().flatMap(what).distinct().sorted().toList();
    }

    private static RoomSummary summary(RoomContent room, RoomOffer offer) {
        return new RoomSummary(room.roomId(), room.roomType(), offer.availableQuantity(),
            offer.known() ? offer.sellable().pricePerNight() : null);
    }
}
