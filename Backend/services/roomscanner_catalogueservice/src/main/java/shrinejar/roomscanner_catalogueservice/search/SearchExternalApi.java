package shrinejar.roomscanner_catalogueservice.search;

import java.util.List;

import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;

/**
 * The search rules every room search shares (guide, "Search"): CP's provider search (K2), a provider's rooms (K3),
 * a provider's own search (P1) and event recommendations (E1). The callers add prices, free rooms and paging.
 */
public interface SearchExternalApi {

    /**
     * Rooms that pass the narrowing (ACTIVE, provider known, city, provider type) and, when anything was asked
     * for, score at least 1 point. Best provider first, then provider name A to Z ignoring case and accents, then
     * providerId; within a provider, its best room first, then roomId.
     */
    List<RoomMatch> search(SearchQuery query);
}
