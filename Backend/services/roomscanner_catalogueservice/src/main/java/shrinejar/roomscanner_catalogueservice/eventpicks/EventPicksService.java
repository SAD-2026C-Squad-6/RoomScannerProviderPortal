package shrinejar.roomscanner_catalogueservice.eventpicks;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.eventpicks.dto.EventPick;
import shrinejar.roomscanner_catalogueservice.rating.RatingExternalApi;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;

/** Ranks a city's providers by CP's ratings (PP-EVENT-S02) and adds each one's cheapest room. */
@Service
class EventPicksService implements EventPicksApi {

    static final int PICKS = 2;

    private final SearchExternalApi searchExternalApi;
    private final RatingExternalApi ratingExternalApi;
    private final ReadModelExternalApi readModelExternalApi;
    private final RoomExternalApi roomExternalApi;

    EventPicksService(
        SearchExternalApi searchExternalApi,
        RatingExternalApi ratingExternalApi,
        ReadModelExternalApi readModelExternalApi,
        RoomExternalApi roomExternalApi) {
        this.searchExternalApi = searchExternalApi;
        this.ratingExternalApi = ratingExternalApi;
        this.readModelExternalApi = readModelExternalApi;
        this.roomExternalApi = roomExternalApi;
    }

    /** A provider with its rooms in the city. "average" is null while nobody has rated it. */
    private record Candidate(RoomMatch provider, List<UUID> roomIds, BigDecimal average, int reviews) {

        // The rest of the order, by name and then id, is the one the search already has
        private static final Comparator<Candidate> BEST_RATED_FIRST =
            Comparator.comparing(Candidate::average, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparingInt(Candidate::reviews).reversed();
    }

    @Override
    public Optional<List<EventPick>> picksFor(String cityId) {
        Map<UUID, List<RoomMatch>> providers = new LinkedHashMap<>();
        for (RoomMatch room : searchExternalApi.search(new SearchQuery(cityId, null, null, Set.of(), Set.of(), Set.of()))) {
            providers.computeIfAbsent(room.providerId(), providerId -> new ArrayList<>()).add(room);
        }

        List<Candidate> candidates = new ArrayList<>();
        for (List<RoomMatch> rooms : providers.values()) {
            // CP's contract takes one provider per request. The first one it leaves unanswered ends this attempt: a
            // ranking without it could be wrong, and asking for the others would only wait as long again
            Optional<RatingStatistics> rating = ratingExternalApi.overall(rooms.getFirst().providerId());
            if (rating.isEmpty()) {
                return Optional.empty();
            }
            RatingStatistics.Aggregate overall = rating.get().overall();
            candidates.add(new Candidate(rooms.getFirst(), rooms.stream().map(RoomMatch::roomId).toList(),
                overall.count() == 0 ? null : overall.average(), overall.count()));
        }
        List<Candidate> best = candidates.stream().sorted(Candidate.BEST_RATED_FIRST).limit(PICKS).toList();

        List<UUID> roomIds = best.stream().flatMap(candidate -> candidate.roomIds().stream()).toList();
        Map<UUID, RoomOffer> offers = readModelExternalApi.read(roomIds, null);
        Map<UUID, RoomContent> rooms = roomExternalApi.activeRooms(roomIds);
        return Optional.of(best.stream().map(candidate -> pick(candidate, offers, rooms)).toList());
    }

    private static EventPick pick(Candidate candidate, Map<UUID, RoomOffer> offers, Map<UUID, RoomContent> rooms) {
        Optional<UUID> cheapest = candidate.roomIds().stream()
            .filter(roomId -> offers.get(roomId).known() && rooms.containsKey(roomId))
            .min(Comparator.comparingLong((UUID roomId) -> price(offers, roomId).amount()).thenComparing(UUID::toString));
        RoomMatch provider = candidate.provider();
        return new EventPick(provider.providerId(), provider.companyName(), provider.logoUrl(), provider.providerType().name(),
            candidate.average(),
            cheapest.map(roomId -> price(offers, roomId)).orElse(null),
            cheapest.map(roomId -> rooms.get(roomId).name()).orElse(null),
            cheapest.map(roomId -> rooms.get(roomId).roomType()).orElse(null));
    }

    private static Money price(Map<UUID, RoomOffer> offers, UUID roomId) {
        return offers.get(roomId).sellable().pricePerNight();
    }
}
