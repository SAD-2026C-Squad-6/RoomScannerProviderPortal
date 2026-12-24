package shrinejar.roomscanner_catalogueservice.search;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.search.dto.RoomMatch;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;

/** Reads the search box into filters, then lets the database narrow and score the rooms. */
@Service
class SearchEngine implements SearchExternalApi {

    private final SearchBoxReader searchBoxReader;
    private final RoomSearchRepository roomSearchRepository;

    SearchEngine(SearchBoxReader searchBoxReader, RoomSearchRepository roomSearchRepository) {
        this.searchBoxReader = searchBoxReader;
        this.roomSearchRepository = roomSearchRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RoomMatch> search(SearchQuery query) {
        return roomSearchRepository.findMatches(query.cityId(), query.providerId(), searchBoxReader.read(query));
    }
}
