package shrinejar.roomscanner_catalogueservice.search;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/**
 * What a search asks for, from the filters and the typed words together. Provider types narrow the results;
 * the rest scores rooms. Sets, so a word typed twice or also picked as a filter counts once.
 */
record SearchCriteria(
    Set<ProviderType> providerTypes,
    Set<RoomType> roomTypes,
    Set<Amenity> amenities,
    Set<String> nameWords) {

    static SearchCriteria fromFilters(SearchQuery query) {
        SearchCriteria criteria = new SearchCriteria(EnumSet.noneOf(ProviderType.class), EnumSet.noneOf(RoomType.class),
            EnumSet.noneOf(Amenity.class), new LinkedHashSet<>());
        criteria.providerTypes.addAll(query.providerTypes());
        criteria.roomTypes.addAll(query.roomTypes());
        criteria.amenities.addAll(query.amenities());
        return criteria;
    }

    void add(SearchTerm term) {
        switch (term.codeType()) {
            case PROVIDER_TYPE -> providerTypes.add(ProviderType.valueOf(term.code()));
            case ROOM_TYPE -> roomTypes.add(RoomType.valueOf(term.code()));
            case AMENITY -> amenities.add(Amenity.valueOf(term.code()));
        }
    }

    /** Without anything to score, every room that fits the city and provider type stays, with 0 points. */
    boolean scoresRooms() {
        return !(roomTypes.isEmpty() && amenities.isEmpty() && nameWords.isEmpty());
    }
}
