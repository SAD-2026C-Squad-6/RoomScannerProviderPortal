package shrinejar.roomscanner_catalogueservice.search;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;

/**
 * Reads the search box (guide, "Reading the search box"): known phrases become filters, every other word is
 * looked for in provider names. "Single bed free wifi Lotus" asks for SINGLE_TWIN, FREE_WIFI and "lotus".
 */
@Component
class SearchBoxReader {

    // Longest first, so "free wifi" wins over "wifi"
    private static final Comparator<SearchTerm> LONGEST_FIRST =
        Comparator.comparingInt((SearchTerm term) -> term.term().length()).reversed();

    private final SearchTermRepository searchTermRepository;

    SearchBoxReader(SearchTermRepository searchTermRepository) {
        this.searchTermRepository = searchTermRepository;
    }

    SearchCriteria read(SearchQuery query) {
        SearchCriteria criteria = SearchCriteria.fromFilters(query);
        if (query.keyword() == null) {
            return criteria;
        }
        // Spaces on both ends, so a phrase only matches whole words
        String text = " " + searchTermRepository.toSearchText(query.keyword()) + " ";
        List<SearchTerm> terms = searchTermRepository.findTermsIn(text).stream().sorted(LONGEST_FIRST).toList();
        for (SearchTerm term : terms) {
            String phrase = " " + term.term() + " ";
            while (text.contains(phrase)) {
                criteria.add(term);
                text = text.replace(phrase, " ");
            }
        }
        Arrays.stream(text.split(" ")).filter(word -> !word.isEmpty()).forEach(criteria.nameWords()::add);
        return criteria;
    }
}
