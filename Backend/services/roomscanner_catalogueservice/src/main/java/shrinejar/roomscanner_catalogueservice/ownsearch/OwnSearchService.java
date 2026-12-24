package shrinejar.roomscanner_catalogueservice.ownsearch;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchForm;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchPage;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchResult;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchResult.Rating;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchResult.RoomSummary;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.RoomPosition;
import shrinejar.roomscanner_catalogueservice.rating.RatingExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.SearchRules;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;
import shrinejar.roomscanner_catalogueservice.shared.paging.PageRequest;
import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;

/** P1: CP's matching, limited to one provider's rooms, with that provider's ratings from CP. */
@Service
class OwnSearchService implements OwnSearchApi {

    // Rooms read together, times the page size: a page is rarely short after full rooms drop out (guide, "Availability")
    private static final int OVER_FETCH = 2;

    private final SearchExternalApi searchExternalApi;
    private final ReadModelExternalApi readModelExternalApi;
    private final RoomExternalApi roomExternalApi;
    private final CityExternalApi cityExternalApi;
    private final RatingExternalApi ratingExternalApi;

    OwnSearchService(
        SearchExternalApi searchExternalApi,
        ReadModelExternalApi readModelExternalApi,
        RoomExternalApi roomExternalApi,
        CityExternalApi cityExternalApi,
        RatingExternalApi ratingExternalApi) {
        this.searchExternalApi = searchExternalApi;
        this.readModelExternalApi = readModelExternalApi;
        this.roomExternalApi = roomExternalApi;
        this.cityExternalApi = cityExternalApi;
        this.ratingExternalApi = ratingExternalApi;
    }

    private record Found(RoomMatch match, RoomContent room, RoomOffer offer) {}

    @Override
    public OwnSearchPage search(UUID providerId, OwnSearchForm form) {
        int limit = PageRequest.of(null, form.limit()).limit();
        RoomPosition after = form.cursor() == null ? null : RoomPosition.fromCursor(form.cursor());
        SearchQuery query = query(providerId, form);
        Stay stay = stay(form);

        TreeMap<RoomPosition, RoomMatch> matches = new TreeMap<>();
        for (RoomMatch match : searchExternalApi.search(query)) {
            matches.put(new RoomPosition(match.score(), match.roomId()), match);
        }
        List<RoomMatch> candidates = List.copyOf((after == null ? matches : matches.tailMap(after, false)).values());

        // One Redis round trip is almost always enough; another only when too many rooms were full
        List<Found> found = new ArrayList<>();
        for (int from = 0; from < candidates.size() && found.size() <= limit; from += limit * OVER_FETCH) {
            found.addAll(fitting(candidates.subList(from, Math.min(from + limit * OVER_FETCH, candidates.size())), stay, form.guests()));
        }
        if (found.isEmpty()) {
            return new OwnSearchPage(List.of(), null);   // nothing to show a rating beside, so CP is not asked
        }
        List<Found> page = found.size() > limit ? found.subList(0, limit) : found;
        RoomMatch last = page.getLast().match();
        return new OwnSearchPage(List.of(result(providerId, page)),
            found.size() > limit ? new RoomPosition(last.score(), last.roomId()).toCursor() : null);
    }

    // ---------- What was asked for ----------

    private SearchQuery query(UUID providerId, OwnSearchForm form) {
        if (form.cityId() != null && cityExternalApi.findCity(form.cityId()).isEmpty()) {
            throw new BadParameterException("cityId", "Is not in the city list");
        }
        String term = form.term() == null || form.term().isBlank() ? null : form.term();
        if (term != null && term.length() > SearchRules.KEYWORD_MAX) {
            throw new BadParameterException("term", "Must have 1 to " + SearchRules.KEYWORD_MAX + " characters");
        }
        if (form.guests() != null && form.guests() < 1) {
            throw new BadParameterException("guests", "Send a number from 1");
        }
        Set<ProviderType> providerTypes = form.providerType() == null ? Set.of() : Set.of(ProviderType.fromLabel(form.providerType())
            .orElseThrow(() -> new BadParameterException("providerType", "Must be one of "
                + String.join(", ", Stream.of(ProviderType.values()).map(ProviderType::label).toList()))));
        return new SearchQuery(form.cityId(), providerId, term, providerTypes,
            form.roomType() == null ? Set.of() : Set.of(form.roomType()),
            form.amenities() == null ? Set.of() : form.amenities());
    }

    /** Null without dates: prices are shown for any night then, and the quantity is every room of the kind. */
    private Stay stay(OwnSearchForm form) {
        if (form.checkIn() == null && form.checkOut() == null) {
            return null;
        }
        if (form.checkIn() == null || form.checkOut() == null) {
            throw new BadParameterException(form.checkIn() == null ? "checkIn" : "checkOut", "Send both dates, or neither");
        }
        SearchRules.problemsWith(form.checkIn(), form.checkOut(), cityExternalApi.today(form.cityId())).forEach((field, issue) -> {
            throw new BadParameterException(field, issue);
        });
        return new Stay(form.checkIn(), form.checkOut());
    }

    // ---------- What is shown ----------

    private List<Found> fitting(List<RoomMatch> matches, Stay stay, Integer guests) {
        List<UUID> roomIds = matches.stream().map(RoomMatch::roomId).toList();
        Map<UUID, RoomContent> rooms = roomExternalApi.activeRooms(roomIds);
        Map<UUID, RoomOffer> offers = readModelExternalApi.read(roomIds, stay);
        return matches.stream()
            .filter(match -> rooms.containsKey(match.roomId()))   // not taken off sale since the search
            .map(match -> new Found(match, rooms.get(match.roomId()), offers.get(match.roomId())))
            .filter(found -> guests == null || found.room().capacity() >= guests)
            .filter(found -> found.offer().bookable())
            .toList();
    }

    private OwnSearchResult result(UUID providerId, List<Found> page) {
        RoomMatch provider = page.getFirst().match();
        return new OwnSearchResult(providerId, provider.companyName(), provider.logoUrl(), provider.providerType(),
            offered(page, room -> room.amenities().stream()),
            offered(page, room -> Stream.of(room.roomType())),
            page.stream().map(OwnSearchService::summary).toList(),
            ratingExternalApi.overall(providerId).map(Rating::of).orElse(Rating.UNAVAILABLE));
    }

    private static <T extends Comparable<T>> List<T> offered(List<Found> page, Function<RoomContent, Stream<T>> what) {
        return page.stream().map(Found::room).flatMap(what).distinct().sorted().toList();
    }

    private static RoomSummary summary(Found found) {
        RoomContent room = found.room();
        RoomOffer offer = found.offer();
        if (!offer.known()) {
            return new RoomSummary(room.roomId(), room.name(), room.roomType(), room.branchId(), room.branchName(), room.amenities(),
                null, null, RoomSummary.CHECK_AVAILABILITY);
        }
        // Without dates the read model has no free count to give
        int quantity = offer.availableQuantity() == null ? offer.sellable().baseQuantity() : offer.availableQuantity();
        return new RoomSummary(room.roomId(), room.name(), room.roomType(), room.branchId(), room.branchName(), room.amenities(),
            quantity, offer.sellable().pricePerNight(), null);
    }
}
