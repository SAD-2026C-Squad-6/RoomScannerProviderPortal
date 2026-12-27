package shrinejar.roomscanner_catalogueservice.customersearch;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomPage;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomSearch;
import shrinejar.roomscanner_catalogueservice.image.ImageExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.room.RoomExternalApi;
import shrinejar.roomscanner_catalogueservice.search.SearchExternalApi;
import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomContent;

/** K3: matches one provider's rooms and keeps the free ones, best match first, then the cheapest. */
@Service
class ProviderRoomsService implements ProviderRoomsApi {

    private final SearchExternalApi searchExternalApi;
    private final ReadModelExternalApi readModelExternalApi;
    private final RoomExternalApi roomExternalApi;
    private final ImageExternalApi imageExternalApi;

    ProviderRoomsService(
        SearchExternalApi searchExternalApi,
        ReadModelExternalApi readModelExternalApi,
        RoomExternalApi roomExternalApi,
        ImageExternalApi imageExternalApi) {
        this.searchExternalApi = searchExternalApi;
        this.readModelExternalApi = readModelExternalApi;
        this.roomExternalApi = roomExternalApi;
        this.imageExternalApi = imageExternalApi;
    }

    private record Candidate(RoomMatch match, RoomOffer offer) {

        // A room without a known price comes after the priced ones with the same score
        private static final Comparator<Candidate> ORDER = Comparator.comparingInt((Candidate candidate) -> candidate.match().score()).reversed()
            .thenComparingLong(candidate -> candidate.offer().known() ? candidate.offer().sellable().pricePerNight().amount() : Long.MAX_VALUE)
            .thenComparing(candidate -> candidate.match().roomId().toString());
    }

    @Override
    public Optional<RoomPage> rooms(RoomSearch search) {
        List<RoomMatch> matches = searchExternalApi.search(search.query());
        if (matches.isEmpty()) {
            return hasRoomsOnSale(search.query().providerId()) ? Optional.of(new RoomPage(List.of())) : Optional.empty();
        }
        Map<UUID, RoomOffer> offers = readModelExternalApi.read(matches.stream().map(RoomMatch::roomId).toList(), search.stay());
        List<Candidate> free = matches.stream().map(match -> new Candidate(match, offers.get(match.roomId())))
            .filter(candidate -> candidate.offer().bookable()).sorted(Candidate.ORDER).toList();
        List<UUID> roomIds = free.stream().map(candidate -> candidate.match().roomId()).toList();
        Map<UUID, RoomContent> contents = roomExternalApi.activeRooms(roomIds);
        Map<UUID, List<ImageSummary>> images = imageExternalApi.summariesFor(roomIds);
        return Optional.of(new RoomPage(free.stream()
            .filter(candidate -> contents.containsKey(candidate.match().roomId()))   // not taken off sale since the search
            .map(candidate -> result(contents.get(candidate.match().roomId()), candidate.offer(),
                images.getOrDefault(candidate.match().roomId(), List.of())))
            .toList()));
    }

    private boolean hasRoomsOnSale(UUID providerId) {
        return !searchExternalApi.search(new SearchQuery(null, providerId, null, Set.of(), Set.of(), Set.of())).isEmpty();
    }

    private static RoomResult result(RoomContent room, RoomOffer offer, List<ImageSummary> images) {
        return new RoomResult(room.roomId(), room.branchId(), room.branchName(), room.branchAddress(), room.cityId(), room.cityName(),
            room.name(), room.roomType(), room.capacity(), room.amenities(), images.stream().map(ImageSummary::fullUrl).toList(),
            offer.availableQuantity(),
            offer.known() ? offer.sellable().pricePerNight() : null,
            offer.known() ? offer.sellable().discount() : null);
    }
}
